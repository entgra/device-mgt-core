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

import io.entgra.device.mgt.core.device.mgt.api.jaxrs.service.impl.admin.DeviceManagementAdminServiceImpl;
import io.entgra.device.mgt.core.device.mgt.api.jaxrs.service.impl.util.BillingExclusionAccessChecker;
import io.entgra.device.mgt.core.device.mgt.api.jaxrs.service.impl.util.LogCapture;
import io.entgra.device.mgt.core.device.mgt.common.exceptions.DeviceManagementException;
import org.testng.Assert;
import org.testng.annotations.Test;

import javax.ws.rs.core.Response;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Tests of the serial search resource of the billing administration. Task: 21636-T05.
 * Scenario: BDE-AC-014 (UT-16): only a super-tenant caller with the Billing permission is served, a short term is
 * refused, and a refused or short request never reaches the query.
 */
public class DeviceManagementAdminServiceSerialSearchTest {

    private static class Caller implements BillingExclusionAccessChecker {
        private final boolean superTenant;
        private final boolean permitted;

        Caller(boolean superTenant, boolean permitted) {
            this.superTenant = superTenant;
            this.permitted = permitted;
        }

        @Override
        public boolean isSuperTenantCaller() {
            return superTenant;
        }

        @Override
        public boolean isPermitted() {
            return superTenant && permitted;
        }
    }

    private static class TestResource extends DeviceManagementAdminServiceImpl {
        final List<String> queries = new ArrayList<>();
        boolean fail;

        TestResource(BillingExclusionAccessChecker checker) {
            super(checker);
        }

        @Override
        protected List<String> searchBillingSerials(String normalizedPrefix, int limit)
                throws DeviceManagementException {
            queries.add(normalizedPrefix + ":" + limit);
            if (fail) {
                throw new DeviceManagementException("The database refused the request");
            }
            return Arrays.asList("ZZZ-000", "ZZZ-001");
        }
    }

    private final Caller p = new Caller(true, true);
    private final Caller q = new Caller(true, false);
    private final Caller r = new Caller(false, true);

    @Test(description = "21636-T05 BDE-AC-014 UT-16: the permitted caller gets the results of the trimmed, upper-cased "
            + "term, limited to 20 serials")
    @SuppressWarnings("unchecked")
    public void testPermittedCallerIsServed() {
        TestResource resource = new TestResource(p);
        Response response = resource.getBillingSerials("  zzz ");
        Assert.assertEquals(response.getStatus(), 200);
        List<String> body = (List<String>) response.getEntity();
        Assert.assertEquals(body.size(), 2);
        Assert.assertEquals(body, Arrays.asList("ZZZ-000", "ZZZ-001"));
        Assert.assertEquals(resource.queries, java.util.Collections.singletonList("ZZZ:20"));
    }

    @Test(description = "21636-T05 BDE-AC-014 UT-16: a caller without the permission, and a caller of another tenant, "
            + "get 403 for any term and no query runs")
    public void testRefusedCallersGet403WithoutAQuery() {
        for (Caller caller : new Caller[]{q, r}) {
            TestResource resource = new TestResource(caller);
            for (String term : new String[]{"ZZZ", "ZZ", "", null}) {
                Assert.assertEquals(resource.getBillingSerials(term).getStatus(), 403, "term: " + term);
            }
            Assert.assertTrue(resource.queries.isEmpty(), "no query for a refused caller");
        }
    }

    @Test(description = "21636-T05 BDE-AC-014 UT-16: a term below 3 characters after trimming, a blank term and a "
            + "missing term get 400 and no query runs")
    public void testShortTermsGet400WithoutAQuery() {
        TestResource resource = new TestResource(p);
        for (String term : new String[]{"ZZ", "  ZZ  ", "", "   ", null}) {
            Assert.assertEquals(resource.getBillingSerials(term).getStatus(), 400, "term: " + term);
        }
        Assert.assertTrue(resource.queries.isEmpty(), "no query for a short term");
    }

    @Test(description = "21636-T05 BDE-AC-014 UT-16: a failed query gives 500, and neither the response nor the log "
            + "holds the term")
    public void testFailureGives500WithoutTheTerm() throws Exception {
        LogCapture capture = new LogCapture().install(DeviceManagementAdminServiceImpl.class);
        try {
            TestResource resource = new TestResource(p);
            resource.fail = true;
            Response response = resource.getBillingSerials("SECRET-TERM");
            Assert.assertEquals(response.getStatus(), 500);
            Assert.assertFalse(String.valueOf(response.getEntity()).contains("SECRET"));
            Assert.assertFalse(capture.lines().isEmpty(), "the failure is logged");
            for (String line : capture.lines()) {
                Assert.assertFalse(line.contains("SECRET"), "term in log line: " + line);
            }
        } finally {
            capture.restore();
        }
    }
}
