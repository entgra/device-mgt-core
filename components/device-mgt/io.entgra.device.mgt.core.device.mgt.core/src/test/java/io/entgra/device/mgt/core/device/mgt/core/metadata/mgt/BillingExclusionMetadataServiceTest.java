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

package io.entgra.device.mgt.core.device.mgt.core.metadata.mgt;

import io.entgra.device.mgt.core.device.mgt.common.PaginationRequest;
import io.entgra.device.mgt.core.device.mgt.common.PaginationResult;
import io.entgra.device.mgt.core.device.mgt.common.exceptions.MetadataManagementException;
import io.entgra.device.mgt.core.device.mgt.common.metadata.mgt.Metadata;
import io.entgra.device.mgt.core.device.mgt.core.billing.BillingExclusionList;
import io.entgra.device.mgt.core.device.mgt.core.common.BaseDeviceManagementTest;
import io.entgra.device.mgt.core.device.mgt.core.common.LogCapture;
import io.entgra.device.mgt.core.device.mgt.core.metadata.mgt.dao.MetadataDAO;
import io.entgra.device.mgt.core.device.mgt.core.metadata.mgt.dao.MetadataManagementDAOException;
import io.entgra.device.mgt.core.device.mgt.core.metadata.mgt.dao.MetadataManagementDAOFactory;
import io.entgra.device.mgt.core.device.mgt.core.metadata.mgt.dao.impl.AbstractMetadataDAOImpl;
import io.entgra.device.mgt.core.device.mgt.core.metadata.mgt.dao.impl.GenericMetadataDAOImpl;
import org.testng.Assert;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;
import org.wso2.carbon.context.PrivilegedCarbonContext;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

/**
 * Service level tests of the exclusion list entry. Task: 21636-T02.
 * Scenarios: BDE-AC-006 (UT-03), BDE-AC-018 (UT-19), BDE-AC-019 (UT-20, service part).
 */
public class BillingExclusionMetadataServiceTest extends BaseDeviceManagementTest {

    private static final String KEY = "BILLING_EXCLUDED_DEVICES";
    private static final int SUB_TENANT_ID = 4711;
    private MetadataManagementServiceImpl service;

    @BeforeClass
    @Override
    public void init() throws Exception {
        service = new MetadataManagementServiceImpl();
    }

    @AfterClass
    public void cleanUp() throws Exception {
        for (String key : new String[]{KEY, "ZK1", "ZK2", "ZK3", "ZK4", "PLAIN_KEY", "BILLING_OBJECT_LIST",
                "BILLING_AAA_OBJECTS"}) {
            try {
                service.deleteMetadata(key);
            } catch (Exception ignored) {
                // the entry may not exist
            }
        }
    }

    private static Metadata metadata(String key, String value) {
        Metadata metadata = new Metadata();
        metadata.setMetaKey(key);
        metadata.setMetaValue(value);
        return metadata;
    }

    private void asTenant(int tenantId, Runnable body) {
        PrivilegedCarbonContext.startTenantFlow();
        try {
            PrivilegedCarbonContext.getThreadLocalCarbonContext().setTenantId(tenantId);
            body.run();
        } finally {
            PrivilegedCarbonContext.endTenantFlow();
        }
    }

    @Test(description = "21636-T02 BDE-AC-006 UT-03: a sub-tenant read of the key returns the super-tenant list")
    public void testSubTenantReadsTheSuperTenantList() throws Exception {
        service.createMetadata(metadata(KEY, "[\"SN-B\"]"));
        service.createMetadata(metadata("PLAIN_KEY", "super-plain"));
        final Metadata[] results = new Metadata[3];
        final Exception[] failure = new Exception[1];
        asTenant(SUB_TENANT_ID, () -> {
            try {
                // the sub-tenant keeps its own copy of the same key, which must be ignored
                service.createMetadata(metadata(KEY, "[\"SN-A\"]"));
                service.createMetadata(metadata("PLAIN_KEY", "sub-plain"));
                results[0] = service.retrieveMetadata(KEY);
                results[1] = service.retrieveMetadata("PLAIN_KEY");
            } catch (Exception e) {
                failure[0] = e;
            }
        });
        Assert.assertNull(failure[0], String.valueOf(failure[0]));
        Assert.assertEquals(results[0].getMetaValue(), "[\"SN-B\"]", "the global list is read");
        Assert.assertEquals(results[1].getMetaValue(), "sub-plain", "other keys stay per tenant");

        asTenant(SUB_TENANT_ID, () -> {
            try {
                service.deleteMetadata(KEY);
                service.deleteMetadata("PLAIN_KEY");
            } catch (Exception e) {
                failure[0] = e;
            }
        });
        Assert.assertNull(failure[0], String.valueOf(failure[0]));
        service.deleteMetadata(KEY);
        service.deleteMetadata("PLAIN_KEY");
    }

    @Test(description = "21636-T02 BDE-AC-018 UT-19: the list and the search omit the key for a caller without the "
            + "permission, with counts and pages that exclude it", dependsOnMethods = "testSubTenantReadsTheSuperTenantList")
    public void testListAndSearchOmitTheKey() throws Exception {
        // the shared test database may hold entries of other tests, so every count is relative to the start
        int others = (int) service.retrieveAllMetadata(new PaginationRequest(0, 100)).getRecordsTotal();
        service.createMetadata(metadata(KEY, "[\"SN-B\"]"));
        for (String key : new String[]{"ZK1", "ZK2", "ZK3", "ZK4"}) {
            service.createMetadata(metadata(key, "v-" + key));
        }
        try {
            // caller P (permitted): everything is visible
            PaginationResult all = service.retrieveAllMetadata(new PaginationRequest(0, 100));
            Assert.assertEquals(all.getRecordsTotal(), others + 5);
            Assert.assertTrue(keys(all).contains(KEY));

            // caller Q: the count and every page of size 1 exclude the key and no page is empty before the last
            List<String> pages = new ArrayList<>();
            for (int page = 0; page < others + 4; page++) {
                PaginationRequest request = new PaginationRequest(page, 1);
                BillingExclusionList.hideFrom(request);
                PaginationResult result = service.retrieveAllMetadata(request);
                Assert.assertEquals(result.getRecordsTotal(), others + 4, "count excludes the key");
                Assert.assertEquals(keys(result).size(), 1, "page " + page + " holds exactly one entry");
                pages.addAll(keys(result));
            }
            Assert.assertEquals(pages.size(), others + 4);
            Assert.assertFalse(pages.contains(KEY));
            Assert.assertTrue(pages.containsAll(java.util.Arrays.asList("ZK1", "ZK2", "ZK3", "ZK4")));
            PaginationRequest beyond = new PaginationRequest(others + 4, 1);
            BillingExclusionList.hideFrom(beyond);
            Assert.assertTrue(keys(service.retrieveAllMetadata(beyond)).isEmpty());

            PaginationRequest wide = new PaginationRequest(0, 100);
            BillingExclusionList.hideFrom(wide);
            PaginationResult wideResult = service.retrieveAllMetadata(wide);
            Assert.assertEquals(keys(wideResult).size(), others + 4);
            Assert.assertFalse(keys(wideResult).contains(KEY));

            // search: P sees the key, Q never does and the count excludes it
            for (String filter : new String[]{"BILLING", "EXCLUDED", "DEVICES"}) {
                PaginationRequest p = new PaginationRequest(0, 10);
                p.setFilter(filter);
                PaginationResult pResult = service.searchMetadata(p);
                Assert.assertEquals(pResult.getRecordsTotal(), 1, "P search " + filter);
                Assert.assertTrue(keys(pResult).contains(KEY));

                PaginationRequest q = new PaginationRequest(0, 10);
                q.setFilter(filter);
                BillingExclusionList.hideFrom(q);
                PaginationResult qResult = service.searchMetadata(q);
                Assert.assertEquals(qResult.getRecordsTotal(), 0, "Q search count " + filter);
                Assert.assertTrue(keys(qResult).isEmpty(), "Q search " + filter);
            }
            PaginationRequest broad = new PaginationRequest(0, 2);
            broad.setFilter("ZK");
            BillingExclusionList.hideFrom(broad);
            PaginationResult broadResult = service.searchMetadata(broad);
            Assert.assertEquals(broadResult.getRecordsTotal(), 4);
            Assert.assertEquals(keys(broadResult).size(), 2);

            // A property-filter search must not fail because the exclusion list is an array of strings.
            service.createMetadata(metadata("BILLING_OBJECT_LIST", "[{\"name\":\"billing-item\"}]"));
            PaginationRequest ordinary = new PaginationRequest(0, 10);
            ordinary.setFilter("BILLING");
            PaginationResult ordinaryResult = service.searchMetadata(ordinary);
            Assert.assertTrue(keys(ordinaryResult).contains(KEY),
                    "an ordinary search without a property filter still includes the exclusion key");
            Assert.assertTrue(keys(ordinaryResult).contains("BILLING_OBJECT_LIST"));

            PaginationRequest filtered = new PaginationRequest(0, 10);
            filtered.setFilter("BILLING");
            filtered.setCustomProperty(java.util.Collections.singletonMap("name", "billing"));
            PaginationResult filteredResult = service.searchMetadata(filtered);
            Assert.assertTrue(keys(filteredResult).contains("BILLING_OBJECT_LIST"),
                    "the matching object-based row remains available");
            Metadata matching = null;
            @SuppressWarnings("unchecked")
            List<Metadata> filteredData = (List<Metadata>) filteredResult.getData();
            for (Metadata entry : filteredData) {
                if ("BILLING_OBJECT_LIST".equals(entry.getMetaKey())) {
                    matching = entry;
                }
            }
            Assert.assertNotNull(matching);
            Assert.assertTrue(matching.getMetaValue().contains("billing-item"),
                    "the matching object remains on the result page: " + matching.getMetaValue());

            // A matching object key that sorts before the exclusion key must not leak its payload.
            service.createMetadata(metadata("BILLING_AAA_OBJECTS", "[{\"name\":\"billing-item\"}]"));
            PaginationRequest ordered = new PaginationRequest(0, 10);
            ordered.setFilter("BILLING");
            ordered.setCustomProperty(java.util.Collections.singletonMap("name", "billing"));
            PaginationResult orderedResult = service.searchMetadata(ordered);
            Metadata exclusion = null;
            Metadata earlierMatch = null;
            @SuppressWarnings("unchecked")
            List<Metadata> orderedData = (List<Metadata>) orderedResult.getData();
            for (Metadata entry : orderedData) {
                if (KEY.equals(entry.getMetaKey())) {
                    exclusion = entry;
                }
                if ("BILLING_AAA_OBJECTS".equals(entry.getMetaKey())) {
                    earlierMatch = entry;
                }
            }
            Assert.assertTrue(keys(orderedResult).indexOf("BILLING_AAA_OBJECTS")
                            < keys(orderedResult).indexOf(KEY),
                    "the matching object key sorts before the exclusion key: " + keys(orderedResult));
            Assert.assertNotNull(earlierMatch, "the earlier matching object row remains available");
            Assert.assertTrue(earlierMatch.getMetaValue().contains("billing-item"),
                    "the earlier matching object remains on the result page: " + earlierMatch.getMetaValue());
            Assert.assertNotNull(exclusion, "the permitted property-filter search still returns the exclusion key");
            Assert.assertFalse(exclusion.getMetaValue().contains("billing-item"),
                    "the exclusion row must not inherit the previous row's payload: " + exclusion.getMetaValue());
        } finally {
            for (String key : new String[]{KEY, "ZK1", "ZK2", "ZK3", "ZK4", "BILLING_OBJECT_LIST",
                    "BILLING_AAA_OBJECTS"}) {
                service.deleteMetadata(key);
            }
        }
    }

    private static List<String> keys(PaginationResult result) {
        List<String> keys = new ArrayList<>();
        @SuppressWarnings("unchecked")
        List<Metadata> data = (List<Metadata>) result.getData();
        for (Metadata metadata : data) {
            keys.add(metadata.getMetaKey());
        }
        return keys;
    }

    @Test(description = "21636-T02 BDE-AC-019 UT-20: no log line of the service or the data access layer holds a serial "
            + "when the key is created, updated, read and deleted", dependsOnMethods = "testListAndSearchOmitTheKey")
    public void testNoSerialIsLoggedOnSuccess() throws Exception {
        LogCapture capture = new LogCapture().install(MetadataManagementServiceImpl.class,
                AbstractMetadataDAOImpl.class, GenericMetadataDAOImpl.class);
        try {
            service.createMetadata(metadata(KEY, "[\"SN-LOGCHECK-1\"]"));
            service.updateMetadata(metadata(KEY, "[\"SN-LOGCHECK-1\", \"SN-LOGCHECK-2\"]"));
            service.retrieveMetadata(KEY);
            service.deleteMetadata(KEY);
            Assert.assertFalse(capture.lines().isEmpty(), "the service must still log for the key");
            for (String line : capture.lines()) {
                Assert.assertFalse(line.contains("SN-LOGCHECK"), "serial in log line: " + line);
            }

            // a different key keeps its normal logging
            capture.clear();
            service.createMetadata(metadata("PLAIN_KEY", "plain-value"));
            boolean plainLogged = false;
            for (String line : capture.lines()) {
                plainLogged = plainLogged || line.contains("plain-value");
            }
            Assert.assertTrue(plainLogged, "logs of other keys are unchanged: " + capture.lines());
            service.deleteMetadata("PLAIN_KEY");
        } finally {
            capture.restore();
        }
    }

    @Test(description = "21636-T02 BDE-AC-019 UT-20: no log line or error message holds a serial when the data "
            + "access layer fails", dependsOnMethods = "testNoSerialIsLoggedOnSuccess")
    public void testNoSerialIsLoggedWhenTheDataLayerFails() throws Exception {
        LogCapture capture = new LogCapture().install(MetadataManagementServiceImpl.class,
                AbstractMetadataDAOImpl.class, GenericMetadataDAOImpl.class);
        try {
            MetadataDAO real = MetadataManagementDAOFactory.getMetadataDAO();
            // failing create: the row does not exist and the insert throws
            try {
                new MetadataManagementServiceImpl(failingOn(real, "addMetadata"))
                        .createMetadata(metadata(KEY, "[\"SN-LOGCHECK-2\"]"));
                Assert.fail("The create must fail");
            } catch (MetadataManagementException expected) {
                Assert.assertFalse(String.valueOf(expected.getMessage()).contains("SN-LOGCHECK"),
                        "the exception message is not allowed to carry a serial");
            }
            // failing update on an existing row
            service.createMetadata(metadata(KEY, "[\"SN-LOGCHECK-1\"]"));
            try {
                new MetadataManagementServiceImpl(failingOn(real, "updateMetadata"))
                        .updateMetadata(metadata(KEY, "[\"SN-LOGCHECK-1\", \"SN-LOGCHECK-2\"]"));
                Assert.fail("The update must fail");
            } catch (MetadataManagementException expected) {
                Assert.assertFalse(String.valueOf(expected.getMessage()).contains("SN-LOGCHECK"),
                        "the exception message is not allowed to carry a serial");
            }
            Assert.assertFalse(capture.lines().isEmpty());
            for (String line : capture.lines()) {
                Assert.assertFalse(line.contains("SN-LOGCHECK"), "serial in log line: " + line);
            }
        } finally {
            capture.restore();
            service.deleteMetadata(KEY);
        }
    }

    private MetadataDAO failingOn(final MetadataDAO real, final String methodName) {
        return (MetadataDAO) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{MetadataDAO.class},
                (proxy, method, args) -> {
                    if (method.getName().equals(methodName)) {
                        throw new MetadataManagementDAOException("simulated data access failure");
                    }
                    try {
                        return method.invoke(real, args);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
    }
    @Test(description = "21636-T02: when the write succeeds but commit fails, update must fail so the API cannot "
            + "report success while Usage still reads the previous list",
            dependsOnMethods = "testNoSerialIsLoggedWhenTheDataLayerFails")
    public void testUpdateFailsWhenCommitFailsAfterSuccessfulWrite() throws Exception {
        service.createMetadata(metadata(KEY, "[\"SN-BEFORE\"]"));
        MetadataDAO real = MetadataManagementDAOFactory.getMetadataDAO();
        try {
            new MetadataManagementServiceImpl(failingCommitAfter(real, "updateMetadata"))
                    .updateMetadata(metadata(KEY, "[\"SN-AFTER\"]"));
            Assert.fail("The update must fail when commit fails");
        } catch (MetadataManagementException expected) {
            Assert.assertTrue(String.valueOf(expected.getMessage()).toLowerCase().contains("transaction")
                            || String.valueOf(expected.getCause()).toLowerCase().contains("commit"),
                    "the failure must name the transaction/commit: " + expected);
        }
        Metadata still = service.retrieveMetadata(KEY);
        Assert.assertEquals(still.getMetaValue(), "[\"SN-BEFORE\"]",
                "a failed commit must leave the previous list for Usage to read");
        service.deleteMetadata(KEY);
    }

    /**
     * Runs the real DAO write, then replaces the thread-bound connection so {@code commit} throws.
     */
    private MetadataDAO failingCommitAfter(final MetadataDAO real, final String methodName) {
        return (MetadataDAO) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{MetadataDAO.class},
                (proxy, method, args) -> {
                    if (method.getName().equals(methodName)) {
                        try {
                            Object result = method.invoke(real, args);
                            wrapCurrentConnectionSoCommitFails();
                            return result;
                        } catch (InvocationTargetException e) {
                            throw e.getCause();
                        }
                    }
                    try {
                        return method.invoke(real, args);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
    }

    private void wrapCurrentConnectionSoCommitFails() throws Exception {
        java.lang.reflect.Field field = MetadataManagementDAOFactory.class.getDeclaredField("currentConnection");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        ThreadLocal<java.sql.Connection> local =
                (ThreadLocal<java.sql.Connection>) field.get(null);
        final java.sql.Connection real = local.get();
        Assert.assertNotNull(real, "a connection must be bound after the write");
        java.sql.Connection failing = (java.sql.Connection) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[]{java.sql.Connection.class},
                (proxy, method, args) -> {
                    if ("commit".equals(method.getName())) {
                        throw new java.sql.SQLException("simulated commit failure");
                    }
                    try {
                        return method.invoke(real, args);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
        local.set(failing);
    }

}
