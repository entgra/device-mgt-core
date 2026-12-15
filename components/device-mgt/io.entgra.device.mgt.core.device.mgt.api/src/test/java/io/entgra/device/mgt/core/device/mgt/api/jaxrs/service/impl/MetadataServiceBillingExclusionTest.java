/*
 * Copyright (c) 2018 - 2026, Entgra (Pvt) Ltd. (http://www.entgra.io) All Rights Reserved.
 *
 * Entgra (Pvt) Ltd. licenses this file to you under the Apache License,
 * Version 2.0 (the "License"); you may not use this file except
 * in compliance with the License.
 * You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied. See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */

package io.entgra.device.mgt.core.device.mgt.api.jaxrs.service.impl;

import io.entgra.device.mgt.core.device.mgt.api.jaxrs.beans.ErrorResponse;
import io.entgra.device.mgt.core.device.mgt.api.jaxrs.beans.MetadataList;
import io.entgra.device.mgt.core.device.mgt.api.jaxrs.service.impl.util.BillingExclusionAccessChecker;
import io.entgra.device.mgt.core.device.mgt.api.jaxrs.service.impl.util.InputValidationException;
import io.entgra.device.mgt.core.device.mgt.api.jaxrs.service.impl.util.LogCapture;
import io.entgra.device.mgt.core.device.mgt.api.jaxrs.service.impl.util.RequestValidationUtil;
import io.entgra.device.mgt.core.device.mgt.common.PaginationRequest;
import io.entgra.device.mgt.core.device.mgt.common.PaginationResult;
import io.entgra.device.mgt.core.device.mgt.common.exceptions.MetadataKeyAlreadyExistsException;
import io.entgra.device.mgt.core.device.mgt.common.exceptions.MetadataKeyNotFoundException;
import io.entgra.device.mgt.core.device.mgt.common.exceptions.MetadataManagementException;
import io.entgra.device.mgt.core.device.mgt.common.metadata.mgt.Metadata;
import io.entgra.device.mgt.core.device.mgt.common.metadata.mgt.MetadataManagementService;
import io.entgra.device.mgt.core.device.mgt.core.billing.BillingExclusionList;
import org.testng.Assert;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import javax.ws.rs.core.Response;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tests of the metadata resource for the billing exclusion list. Task: 21636-T02.
 * Scenarios: BDE-AC-009 (UT-01), BDE-AC-010 (UT-02), BDE-AC-018 (UT-19), BDE-AC-019 (UT-20, resource part),
 * BDE-AC-020 (UT-21).
 */
public class MetadataServiceBillingExclusionTest {

    private static final String KEY = "BILLING_EXCLUDED_DEVICES";
    private static final String[] ALIASES = {"billing_excluded_devices", "BILLING-EXCLUDED-DEVICES",
            "Billing-Excluded-Devices"};

    /**
     * In-memory metadata service with a case-sensitive key comparison, recording every call.
     */
    private static class FakeMetadataService implements MetadataManagementService {
        final Map<String, Metadata> store = new LinkedHashMap<>();
        final List<String> calls = new ArrayList<>();
        PaginationRequest lastRequest;

        @Override
        public Metadata createMetadata(Metadata metadata) throws MetadataKeyAlreadyExistsException {
            calls.add("create:" + metadata.getMetaKey());
            if (store.containsKey(metadata.getMetaKey())) {
                throw new MetadataKeyAlreadyExistsException("exists");
            }
            store.put(metadata.getMetaKey(), metadata);
            return metadata;
        }

        @Override
        public Metadata retrieveMetadata(String metaKey) {
            calls.add("retrieve:" + metaKey);
            return store.get(metaKey);
        }

        @Override
        public List<Metadata> retrieveAllMetadata() {
            return new ArrayList<>(store.values());
        }

        @Override
        public PaginationResult retrieveAllMetadata(PaginationRequest request) {
            calls.add("list");
            lastRequest = request;
            PaginationResult result = new PaginationResult();
            result.setData(new ArrayList<>(store.values()));
            result.setRecordsTotal(store.size());
            return result;
        }

        @Override
        public Metadata updateMetadata(Metadata metadata) throws MetadataManagementException {
            calls.add("update:" + metadata.getMetaKey());
            store.put(metadata.getMetaKey(), metadata);
            return metadata;
        }

        @Override
        public boolean deleteMetadata(String metaKey) throws MetadataKeyNotFoundException {
            calls.add("delete:" + metaKey);
            if (store.remove(metaKey) == null) {
                throw new MetadataKeyNotFoundException("missing");
            }
            return true;
        }

        @Override
        public boolean clearMetadataValue(String metaKey) {
            calls.add("clear:" + metaKey);
            return true;
        }

        @Override
        public PaginationResult searchMetadata(PaginationRequest request) {
            calls.add("search");
            lastRequest = request;
            PaginationResult result = new PaginationResult();
            result.setData(new ArrayList<>(store.values()));
            result.setRecordsTotal(store.size());
            return result;
        }
    }

    private static class Caller implements BillingExclusionAccessChecker {
        final boolean superTenant;
        final boolean usagePermission;

        Caller(boolean superTenant, boolean usagePermission) {
            this.superTenant = superTenant;
            this.usagePermission = usagePermission;
        }

        @Override
        public boolean isSuperTenantCaller() {
            return superTenant;
        }

        @Override
        public boolean isPermitted() {
            return superTenant && usagePermission;
        }
    }

    private static class TestResource extends MetadataServiceImpl {
        final FakeMetadataService service;
        int cacheClears;

        TestResource(BillingExclusionAccessChecker checker, FakeMetadataService service) {
            super(checker);
            this.service = service;
        }

        @Override
        protected MetadataManagementService getMetadataManagementService() {
            return service;
        }

        @Override
        protected void clearBillingCache() {
            cacheClears++;
        }
    }

    private FakeMetadataService service;
    private final Caller p = new Caller(true, true);   // super tenant with the Usage permission
    private final Caller q = new Caller(true, false);  // super tenant without the Usage permission
    private final Caller r = new Caller(false, true);  // another tenant

    @BeforeMethod
    public void setUp() {
        service = new FakeMetadataService();
    }

    private TestResource as(Caller caller) {
        return new TestResource(caller, service);
    }

    private static Metadata metadata(String key, String value) {
        Metadata metadata = new Metadata();
        metadata.setMetaKey(key);
        metadata.setMetaValue(value);
        return metadata;
    }

    private void fixtureE() {
        service.store.put(KEY, metadata(KEY, "[\"SN-B\"]"));
        service.store.put("PER_DEVICE_COST", metadata("PER_DEVICE_COST", "[{\"cost\":1}]"));
        service.calls.clear();
    }

    private static void assertForbidden(Response response, String what) {
        Assert.assertEquals(response.getStatus(), 403, what);
    }

    // ---------------------------------------------------------------------------------------------------------
    // BDE-AC-010 / UT-02
    // ---------------------------------------------------------------------------------------------------------

    @Test(description = "21636-T02 BDE-AC-010 UT-02: the permitted caller reads, updates, deletes, and POST on the "
            + "existing row returns 409")
    public void testPermittedCallerOnExistingRow() {
        fixtureE();
        TestResource resource = as(p);
        Response get = resource.getMetadataEntry(KEY);
        Assert.assertEquals(get.getStatus(), 200);
        Assert.assertEquals(((Metadata) get.getEntity()).getMetaValue(), "[\"SN-B\"]");

        Assert.assertEquals(resource.createMetadataEntry(metadata(KEY, "[\"SN-X\"]")).getStatus(), 409);
        Assert.assertEquals(resource.cacheClears, 0, "a refused create does not clear the cache");
        Assert.assertEquals(service.store.get(KEY).getMetaValue(), "[\"SN-B\"]");

        Assert.assertEquals(resource.updateMetadataEntry(metadata(KEY, "[\"SN-C\"]")).getStatus(), 200);
        Assert.assertEquals(service.store.get(KEY).getMetaValue(), "[\"SN-C\"]");
        Assert.assertEquals(resource.cacheClears, 1);

        Assert.assertEquals(resource.deleteMetadataEntry(KEY).getStatus(), 200);
        Assert.assertFalse(service.store.containsKey(KEY));
        Assert.assertEquals(resource.cacheClears, 1, "DELETE does not clear the cache");
    }

    @Test(description = "21636-T02 BDE-AC-010 UT-02: the permitted caller creates the list on the absent row")
    public void testPermittedCallerOnAbsentRow() {
        TestResource resource = as(p);
        Response created = resource.createMetadataEntry(metadata(KEY, "[\"SN-B\"]"));
        Assert.assertEquals(created.getStatus(), 201);
        Assert.assertEquals(service.store.get(KEY).getMetaValue(), "[\"SN-B\"]");
        Assert.assertEquals(resource.cacheClears, 1);
    }

    @Test(description = "21636-T02 BDE-AC-010 UT-02: callers without the permission or outside the super tenant are "
            + "refused with 403 for every verb, and nothing is read, written or cleared")
    public void testDeniedCallersOnExistingRow() {
        for (Caller caller : new Caller[]{q, r}) {
            service.store.clear();
            fixtureE();
            TestResource resource = as(caller);
            assertForbidden(resource.getMetadataEntry(KEY), "GET");
            assertForbidden(resource.updateMetadataEntry(metadata(KEY, "[\"SN-X\"]")), "PUT");
            assertForbidden(resource.deleteMetadataEntry(KEY), "DELETE");
            assertForbidden(resource.createMetadataEntry(metadata(KEY, "[\"SN-X\"]")), "POST");
            Assert.assertTrue(service.calls.isEmpty(), "the service was called: " + service.calls);
            Assert.assertEquals(resource.cacheClears, 0);
            Assert.assertEquals(service.store.get(KEY).getMetaValue(), "[\"SN-B\"]");
            // other keys are not guarded
            Assert.assertEquals(resource.getMetadataEntry("PER_DEVICE_COST").getStatus(), 200);
        }
    }

    @Test(description = "21636-T02 BDE-AC-010 UT-02: denied callers cannot create the list on the absent row")
    public void testDeniedCallersOnAbsentRow() {
        for (Caller caller : new Caller[]{q, r}) {
            TestResource resource = as(caller);
            assertForbidden(resource.createMetadataEntry(metadata(KEY, "[\"SN-B\"]")), "POST");
            Assert.assertTrue(service.store.isEmpty());
            Assert.assertTrue(service.calls.isEmpty());
            Assert.assertEquals(resource.cacheClears, 0);
        }
    }

    @Test(description = "21636-T02 BDE-AC-010 UT-02: every alias is refused for a denied caller before it can reach "
            + "or create a row, on both the existing and the absent row")
    public void testDeniedCallersWithAliases() {
        for (Caller caller : new Caller[]{q, r}) {
            for (boolean rowPresent : new boolean[]{true, false}) {
                for (String alias : ALIASES) {
                    service.store.clear();
                    if (rowPresent) {
                        fixtureE();
                    }
                    service.calls.clear();
                    Map<String, Metadata> before = new LinkedHashMap<>(service.store);
                    TestResource resource = as(caller);
                    assertForbidden(resource.getMetadataEntry(alias), "GET " + alias);
                    assertForbidden(resource.deleteMetadataEntry(alias), "DELETE " + alias);
                    assertForbidden(resource.createMetadataEntry(metadata(alias, "[\"SN-B\"]")), "POST " + alias);
                    assertForbidden(resource.updateMetadataEntry(metadata(alias, "[\"SN-B\"]")), "PUT " + alias);
                    Assert.assertTrue(service.calls.isEmpty(), "service calls for " + alias + ": " + service.calls);
                    Assert.assertEquals(service.store.keySet(), before.keySet(), "no row created under " + alias);
                    Assert.assertEquals(resource.cacheClears, 0);
                }
            }
        }
    }

    @Test(description = "21636-T02 BDE-AC-010: the guard does not block other keys for any caller")
    public void testOtherKeysAreNotGuarded() {
        for (Caller caller : new Caller[]{p, q, r}) {
            service.store.clear();
            TestResource resource = as(caller);
            Assert.assertEquals(resource.createMetadataEntry(metadata("SOME_KEY", "value")).getStatus(), 201);
            Assert.assertEquals(resource.updateMetadataEntry(metadata("SOME_KEY", "value2")).getStatus(), 200);
            Assert.assertEquals(resource.getMetadataEntry("SOME_KEY").getStatus(), 200);
            Assert.assertEquals(resource.deleteMetadataEntry("SOME_KEY").getStatus(), 200);
        }
    }

    // ---------------------------------------------------------------------------------------------------------
    // BDE-AC-020 / UT-21
    // ---------------------------------------------------------------------------------------------------------

    @Test(description = "21636-T02 BDE-AC-020 UT-21: every spelling of the key reaches the service as the canonical "
            + "key on a case-sensitive store")
    public void testAliasesResolveToCanonicalKey() {
        for (String alias : ALIASES) {
            service.store.clear();
            service.calls.clear();
            TestResource resource = as(p);

            Response created = resource.createMetadataEntry(metadata(alias, "[\"SN-B\"]"));
            Assert.assertEquals(created.getStatus(), 201, "POST " + alias);
            Assert.assertEquals(((Metadata) created.getEntity()).getMetaKey(), KEY);
            Assert.assertEquals(service.store.keySet(), Collections.singleton(KEY));

            Response updated = resource.updateMetadataEntry(metadata(alias, "[\"SN-C\"]"));
            Assert.assertEquals(updated.getStatus(), 200, "PUT " + alias);
            Assert.assertEquals(service.store.keySet(), Collections.singleton(KEY));
            Assert.assertEquals(service.store.get(KEY).getMetaValue(), "[\"SN-C\"]");

            Response got = resource.getMetadataEntry(alias);
            Assert.assertEquals(got.getStatus(), 200, "GET " + alias);
            Assert.assertEquals(((Metadata) got.getEntity()).getMetaKey(), KEY);

            Assert.assertEquals(resource.createMetadataEntry(metadata(alias, "[\"SN-D\"]")).getStatus(), 409,
                    "POST on the present row " + alias);

            Assert.assertEquals(resource.deleteMetadataEntry(alias).getStatus(), 200, "DELETE " + alias);
            Assert.assertTrue(service.store.isEmpty());

            for (String call : service.calls) {
                Assert.assertTrue(call.endsWith(":" + KEY), "the service received '" + call + "'");
            }
            Assert.assertEquals(resource.cacheClears, 2, "POST and PUT clear the cache through " + alias);
        }
    }

    // ---------------------------------------------------------------------------------------------------------
    // BDE-AC-009 / UT-01
    // ---------------------------------------------------------------------------------------------------------

    private static String multibyteOversize() {
        StringBuilder value = new StringBuilder("[\"");
        for (int i = 0; i < 20000; i++) {
            value.append('\u20AC');
        }
        return value.append("\"]").toString();
    }

    @Test(description = "21636-T02 BDE-AC-009 UT-01: every invalid list is rejected with 400, naming the offender, and "
            + "the stored list is unchanged")
    public void testInvalidListsAreRejected() {
        String[][] invalid = {
                {"not json", null},
                {"{\"a\":1}", null},
                {"[\"\"]", null},
                {"[\"  \"]", null},
                {"[1]", "1"},
                {"[\"unknown\"]", "unknown"},
                {"[\"Unknown\"]", "Unknown"},
                {multibyteOversize(), "60000"}};
        for (String[] entry : invalid) {
            for (boolean create : new boolean[]{true, false}) {
                service.store.clear();
                fixtureE();
                TestResource resource = as(p);
                try {
                    if (create) {
                        service.store.remove(KEY);
                        resource.createMetadataEntry(metadata(KEY, entry[0]));
                    } else {
                        resource.updateMetadataEntry(metadata(KEY, entry[0]));
                    }
                    Assert.fail("Must be rejected: " + entry[0].substring(0, Math.min(20, entry[0].length())));
                } catch (InputValidationException e) {
                    Assert.assertEquals(e.getResponse().getStatus(), 400);
                    String message = ((ErrorResponse) e.getResponse().getEntity()).getMessage();
                    if (entry[1] != null) {
                        Assert.assertTrue(message.contains(entry[1]), "message '" + message + "'");
                    }
                }
                Assert.assertTrue(service.calls.isEmpty(), "no service call for an invalid list");
                Assert.assertEquals(resource.cacheClears, 0);
                if (!create) {
                    Assert.assertEquals(service.store.get(KEY).getMetaValue(), "[\"SN-B\"]");
                }
            }
        }
    }

    @Test(description = "21636-T02 BDE-AC-009 UT-01: a valid list is accepted and stored as submitted")
    public void testValidListIsStoredAsSubmitted() {
        TestResource resource = as(p);
        Response created = resource.createMetadataEntry(metadata(KEY, "[\"sn-b \", \"SN-C\"]"));
        Assert.assertEquals(created.getStatus(), 201);
        Assert.assertEquals(service.store.get(KEY).getMetaValue(), "[\"sn-b \", \"SN-C\"]");
        Assert.assertEquals(resource.updateMetadataEntry(metadata(KEY, "[]")).getStatus(), 200);
        Assert.assertEquals(service.store.get(KEY).getMetaValue(), "[]");
    }

    @Test(description = "21636-T02 BDE-AC-009 UT-01: the validation of the other keys is unchanged")
    public void testOtherKeysKeepTheirValidation() {
        try {
            RequestValidationUtil.validateMetadata(metadata("OTHER_KEY", null));
            Assert.fail("metaValue is required");
        } catch (InputValidationException e) {
            Assert.assertEquals(e.getResponse().getStatus(), 400);
        }
        RequestValidationUtil.validateMetadata(metadata("OTHER_KEY", "not json is fine for other keys"));
    }

    // ---------------------------------------------------------------------------------------------------------
    // BDE-AC-018 / UT-19
    // ---------------------------------------------------------------------------------------------------------

    @Test(description = "21636-T02 BDE-AC-018 UT-19: the list and the search hide the key from a super-tenant caller "
            + "without the permission only")
    public void testListAndSearchHideTheKey() {
        fixtureE();
        for (Caller caller : new Caller[]{p, q, r}) {
            boolean expectedHidden = caller == q;
            TestResource resource = as(caller);
            Response list = resource.getAllMetadataEntries(0, 1);
            Assert.assertEquals(list.getStatus(), 200);
            Assert.assertEquals(isHidden(service.lastRequest), expectedHidden, "list");
            Assert.assertNotNull(((MetadataList) list.getEntity()).getMetadataList());
            for (String filter : new String[]{"BILLING", "EXCLUDED", "DEVICES"}) {
                Assert.assertEquals(resource.searchMetadata(filter, null, null, 0, 1).getStatus(), 200);
                Assert.assertEquals(isHidden(service.lastRequest), expectedHidden, "search " + filter);
            }
        }
    }

    private static boolean isHidden(PaginationRequest request) {
        return BillingExclusionList.isHidden(request);
    }

    // ---------------------------------------------------------------------------------------------------------
    // BDE-AC-019 / UT-20 (resource part)
    // ---------------------------------------------------------------------------------------------------------

    @Test(description = "21636-T02 BDE-AC-019 UT-20: no resource or validation log line holds a serial")
    public void testNoSerialIsLogged() throws Exception {
        LogCapture capture = new LogCapture().install(MetadataServiceImpl.class, RequestValidationUtil.class);
        try {
            TestResource resource = as(p);
            Assert.assertEquals(resource.createMetadataEntry(metadata(KEY, "[\"SN-LOGCHECK-1\"]")).getStatus(), 201);
            Assert.assertEquals(resource.updateMetadataEntry(metadata(KEY, "[\"SN-LOGCHECK-1\", \"SN-LOGCHECK-2\"]"))
                    .getStatus(), 200);
            try {
                resource.updateMetadataEntry(metadata(KEY, "[\"unknown\", \"SN-LOGCHECK-2\"]"));
                Assert.fail("The list with unknown must be rejected");
            } catch (InputValidationException expected) {
                Assert.assertEquals(expected.getResponse().getStatus(), 400);
            }
            try {
                resource.updateMetadataEntry(metadata(KEY, "[\"SN-LOGCHECK-2\", 5]"));
                Assert.fail("The list with a number must be rejected");
            } catch (InputValidationException expected) {
                Assert.assertEquals(expected.getResponse().getStatus(), 400);
            }
            // a denied caller with a list in the body
            assertForbidden(as(q).updateMetadataEntry(metadata(KEY, "[\"SN-LOGCHECK-2\"]")), "PUT");
            Assert.assertEquals(resource.deleteMetadataEntry(KEY).getStatus(), 200);
            Assert.assertFalse(capture.lines().isEmpty(), "the rejected saves must still be logged");
            for (String line : capture.lines()) {
                Assert.assertFalse(line.contains("SN-LOGCHECK"), "serial in log line: " + line);
            }

            // other keys keep logging their validation failures
            capture.clear();
            try {
                resource.createMetadataEntry(metadata("OTHER_KEY", null));
            } catch (InputValidationException expected) {
                // expected
            }
            Assert.assertFalse(capture.lines().isEmpty(), "logs for other keys are unchanged");
        } finally {
            capture.restore();
        }
    }

    @Test(description = "21636-T02: the service failure responses for the exclusion key do not carry a serial")
    public void testServiceFailureResponse() {
        TestResource resource = new TestResource(p, service) {
            @Override
            protected MetadataManagementService getMetadataManagementService() {
                return new FakeMetadataService() {
                    @Override
                    public Metadata updateMetadata(Metadata metadata) throws MetadataManagementException {
                        throw new MetadataManagementException("failure");
                    }
                };
            }
        };
        Response response = resource.updateMetadataEntry(metadata(KEY, "[\"SN-LOGCHECK-1\"]"));
        Assert.assertEquals(response.getStatus(), 500);
        Assert.assertFalse(String.valueOf(response.getEntity()).contains("SN-LOGCHECK"));
    }
}
