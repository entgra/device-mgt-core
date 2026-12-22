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

package io.entgra.device.mgt.core.device.mgt.core.service;

import io.entgra.device.mgt.core.device.mgt.common.BillingResponse;
import io.entgra.device.mgt.core.device.mgt.common.Device;
import io.entgra.device.mgt.core.device.mgt.common.PaginationResult;
import io.entgra.device.mgt.core.device.mgt.common.exceptions.DeviceManagementException;
import io.entgra.device.mgt.core.device.mgt.common.exceptions.MetadataManagementException;
import io.entgra.device.mgt.core.device.mgt.common.metadata.mgt.Metadata;
import io.entgra.device.mgt.core.device.mgt.core.billing.BillingExclusionList;
import io.entgra.device.mgt.core.device.mgt.core.cache.BillingCacheManager;
import io.entgra.device.mgt.core.device.mgt.core.cache.impl.BillingCacheManagerImpl;
import io.entgra.device.mgt.core.device.mgt.core.common.BaseDeviceManagementTest;
import io.entgra.device.mgt.core.device.mgt.core.config.DeviceConfigurationManager;
import io.entgra.device.mgt.core.device.mgt.core.config.cache.BillingCacheConfiguration;
import io.entgra.device.mgt.core.device.mgt.core.dao.DeviceManagementDAOException;
import io.entgra.device.mgt.core.device.mgt.core.util.DeviceManagerUtil;
import org.testng.Assert;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.wso2.carbon.base.MultitenantConstants;
import org.wso2.carbon.context.PrivilegedCarbonContext;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * Tests of the billing exclusion in {@link DeviceManagementProviderServiceImpl#createBillingFile}.
 * Tasks: 21636-T03, 21636-T04. The candidate queries, the serial lookup, the usage calculation and the stored
 * list are replaced by controlled stubs through the protected methods of the service, the cache is the real
 * billing cache where a scenario says so. Scenarios: BDE-AC-001 (UT-04), BDE-AC-002 (UT-05), BDE-AC-006 (UT-12),
 * BDE-AC-007 (UT-09), BDE-AC-008 (UT-10), BDE-AC-011 (UT-13), BDE-AC-012 (UT-14), BDE-AC-017 (UT-11),
 * BDE-AC-021 (UT-22).
 */
public class BillingExclusionUsageTest extends BaseDeviceManagementTest {

    private static final String TENANT = "carbon.super";
    private static final double COST_A = 1.005;
    private static final double COST_B = 2.0049;

    private static class InMemoryBillingCache implements BillingCacheManager {
        final Map<String, PaginationResult> entries = new HashMap<>();
        int writes;

        private static String key(String tenant, Timestamp s, Timestamp e, String digest) {
            return tenant + "|" + s + "|" + e + "|" + digest;
        }

        @Override
        public void addBillingToCache(PaginationResult r, String t, Timestamp s, Timestamp e, String digest) {
            writes++;
            entries.put(key(t, s, e, digest), r);
        }

        @Override
        public void removeBillingFromCache(String t, Timestamp s, Timestamp e, String digest) {
            entries.remove(key(t, s, e, digest));
        }

        @Override
        public void removeBillingsFromCache(List<io.entgra.device.mgt.core.device.mgt.core.cache.BillingCacheKey> l) {
            entries.clear();
        }

        @Override
        public void updateBillingInCache(PaginationResult r, String t, Timestamp s, Timestamp e, String digest) {
            entries.put(key(t, s, e, digest), r);
        }

        @Override
        public PaginationResult getBillingFromCache(String t, Timestamp s, Timestamp e, String digest) {
            return entries.get(key(t, s, e, digest));
        }
    }

    private static class TestBillingService extends DeviceManagementProviderServiceImpl {
        volatile String storedList;
        volatile boolean absent = true;
        volatile MetadataManagementException readFailure;
        final Map<Integer, List<String>> serials = new HashMap<>();
        final List<List<Integer>> lookupCalls = new ArrayList<>();
        final List<int[]> candidateQueries = new ArrayList<>(); // tenant id only, per call
        final List<Timestamp[]> periods = new ArrayList<>();
        List<Device> candidates = new ArrayList<>();
        int calculations;
        int failLookupOnCall = -1;
        BillingCacheManager cache = new InMemoryBillingCache();
        volatile CountDownLatch calculationEntered;
        volatile CountDownLatch calculationRelease;

        void setList(String value) {
            storedList = value;
            absent = value == null;
        }

        @Override
        protected Metadata retrieveBillingExclusionMetadata() throws MetadataManagementException {
            if (readFailure != null) {
                throw readFailure;
            }
            if (absent) {
                return null;
            }
            Metadata metadata = new Metadata();
            metadata.setMetaKey(BillingExclusionList.META_KEY);
            metadata.setMetaValue(storedList);
            return metadata;
        }

        @Override
        protected List<Device> getBillingCandidates(int tenantId, Timestamp start, Timestamp end)
                throws DeviceManagementDAOException {
            synchronized (candidateQueries) {
                candidateQueries.add(new int[]{tenantId});
                periods.add(new Timestamp[]{start, end});
            }
            return new ArrayList<>(candidates);
        }

        @Override
        protected Map<Integer, List<String>> getDeviceSerials(List<Integer> deviceIds)
                throws DeviceManagementDAOException {
            synchronized (lookupCalls) {
                lookupCalls.add(new ArrayList<>(deviceIds));
                if (lookupCalls.size() == failLookupOnCall) {
                    throw new DeviceManagementDAOException("lookup batch " + lookupCalls.size() + " failed");
                }
            }
            Map<Integer, List<String>> result = new HashMap<>();
            for (Integer id : deviceIds) {
                if (serials.containsKey(id)) {
                    result.put(id, serials.get(id));
                }
            }
            return result;
        }

        @Override
        protected BillingResponse calculateUsage(String tenantDomain, Timestamp startDate, Timestamp endDate,
                                                 List<Device> allDevices) throws DeviceManagementException {
            CountDownLatch entered = calculationEntered;
            CountDownLatch release = calculationRelease;
            if (entered != null) {
                entered.countDown();
                try {
                    release.await(30, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            synchronized (this) {
                calculations++;
            }
            double total = 0;
            for (Device device : allDevices) {
                total += device.getId() == 1 ? COST_A : device.getId() == 2 ? COST_B : 1.0;
            }
            BillingResponse response = new BillingResponse();
            response.setDevice(new ArrayList<>(allDevices));
            response.setStartDate(startDate.toString());
            response.setEndDate(endDate.toString());
            response.setYear(String.valueOf(startDate.toLocalDateTime().getYear()));
            response.setBillPeriod(startDate + " - " + endDate);
            response.setTotalCostPerYear(Math.round(total * 100.0) / 100.0);
            response.setDeviceCount(allDevices.size());
            return response;
        }

        @Override
        protected BillingCacheManager getBillingCacheManager() {
            return cache;
        }
    }

    private TestBillingService service;

    @BeforeClass
    @Override
    public void init() throws Exception {
        BillingCacheConfiguration cacheConfiguration = new BillingCacheConfiguration();
        cacheConfiguration.setEnabled(true);
        cacheConfiguration.setExpiryTime(0);
        DeviceConfigurationManager.getInstance().getDeviceManagementConfig()
                .setBillingCacheConfiguration(cacheConfiguration);
    }

    @BeforeMethod
    public void setUp() {
        service = new TestBillingService();
        service.candidates = devices(1, 2);
        service.serials.put(1, Collections.singletonList("SN-A"));
        service.serials.put(2, Collections.singletonList("SN-B"));
    }

    private static List<Device> devices(int... ids) {
        List<Device> list = new ArrayList<>();
        for (int id : ids) {
            Device device = new Device();
            device.setId(id);
            device.setDeviceIdentifier("DEV-" + id);
            list.add(device);
        }
        return list;
    }

    private static List<Integer> ids(List<Device> devices) {
        List<Integer> ids = new ArrayList<>();
        for (Device device : devices) {
            ids.add(device.getId());
        }
        return ids;
    }

    @SuppressWarnings("unchecked")
    private static List<BillingResponse> entries(PaginationResult result) {
        return (List<BillingResponse>) result.getData();
    }

    private PaginationResult usage(String from, String to) throws DeviceManagementException {
        return service.createBillingFile(-1234, TENANT, Timestamp.valueOf(from), Timestamp.valueOf(to));
    }

    // ---------------------------------------------------------------------------------------------------------

    @Test(description = "21636-T03 BDE-AC-001 UT-04: an excluded serial leaves the counts and cost and returns when "
            + "the list is emptied")
    public void testExcludedSerialLeavesAndReturns() throws Exception {
        PaginationResult before = usage("2026-01-01 00:00:00", "2026-06-30 23:59:59");
        Assert.assertEquals(before.getTotalDeviceCount(), 2.0);
        Assert.assertEquals(before.getTotalCost(), Math.round((COST_A + COST_B) * 100.0) / 100.0);

        service.setList("[\"SN-B\"]");
        PaginationResult excluded = usage("2026-01-01 00:00:00", "2026-06-30 23:59:59");
        Assert.assertEquals(excluded.getTotalDeviceCount(), 1.0);
        Assert.assertEquals(excluded.getTotalCost(), Math.round(COST_A * 100.0) / 100.0);
        for (BillingResponse entry : entries(excluded)) {
            Assert.assertEquals(entry.getDeviceCount(), 1);
            Assert.assertEquals(ids(entry.getDevice()), Collections.singletonList(1));
        }

        service.setList("[]");
        PaginationResult restored = usage("2026-01-01 00:00:00", "2026-06-30 23:59:59");
        Assert.assertEquals(restored.getTotalDeviceCount(), 2.0);
        Assert.assertEquals(restored.getTotalCost(), before.getTotalCost());
    }

    @Test(description = "21636-T03 BDE-AC-002 UT-05: every period, the full-range entry and the totals agree with "
            + "the retained-only calculation")
    public void testTwoPeriodsAndFullRangeAgree() throws Exception {
        String from = "2026-01-01 00:00:00";
        String to = "2027-01-10 23:59:59";
        PaginationResult unfiltered = usage(from, to);
        // the fixture must produce exactly two periods and the full-range entry
        Assert.assertEquals(entries(unfiltered).size(), 3, "P1, P2 and the full-range entry");
        Assert.assertEquals(service.periods.get(0)[0], Timestamp.valueOf("2026-01-01 00:00:00"));
        Assert.assertEquals(service.periods.get(0)[1], Timestamp.valueOf("2027-01-01 23:59:59"));
        Assert.assertEquals(service.periods.get(1)[0], Timestamp.valueOf("2027-01-02 00:00:00"));
        Assert.assertEquals(service.periods.get(1)[1], Timestamp.valueOf("2027-01-10 23:59:59"));
        Assert.assertEquals(entries(unfiltered).get(0).getDeviceCount(), 2);
        Assert.assertEquals(entries(unfiltered).get(1).getDeviceCount(), 2);

        // the retained-only calculation: device A alone
        service.candidates = devices(1);
        service.cache = new InMemoryBillingCache();
        PaginationResult retainedOnly = usage(from, to);
        service.candidates = devices(1, 2);
        service.cache = new InMemoryBillingCache();
        service.setList("[\"SN-B\"]");
        PaginationResult filtered = usage(from, to);

        Assert.assertEquals(entries(filtered).size(), 3);
        for (int i = 0; i < 3; i++) {
            BillingResponse got = entries(filtered).get(i);
            BillingResponse expected = entries(retainedOnly).get(i);
            Assert.assertEquals(got.getDeviceCount(), expected.getDeviceCount(), "entry " + i);
            Assert.assertEquals(got.getTotalCostPerYear(), expected.getTotalCostPerYear(), "entry " + i);
            Assert.assertEquals(ids(got.getDevice()), ids(expected.getDevice()), "entry " + i);
        }
        Assert.assertEquals(filtered.getTotalCost(), retainedOnly.getTotalCost());
        Assert.assertEquals(filtered.getTotalDeviceCount(), retainedOnly.getTotalDeviceCount());
        double sumOfPeriods = entries(filtered).get(0).getTotalCostPerYear() + entries(filtered).get(1)
                .getTotalCostPerYear();
        Assert.assertEquals(entries(filtered).get(2).getTotalCostPerYear(), Math.round(sumOfPeriods * 100.0) / 100.0);
    }

    @Test(description = "21636-T03 BDE-AC-006 UT-12: a sub-tenant request applies the global list")
    public void testSubTenantRequestAppliesTheGlobalList() throws Exception {
        service.setList("[\"SN-B\"]");
        PaginationResult result = service.createBillingFile(5, "acme.com", Timestamp.valueOf("2026-01-01 00:00:00"),
                Timestamp.valueOf("2026-06-30 23:59:59"));
        Assert.assertEquals(result.getTotalDeviceCount(), 1.0);
        Assert.assertEquals(ids(entries(result).get(0).getDevice()), Collections.singletonList(1));
        for (int[] query : service.candidateQueries) {
            Assert.assertEquals(query[0], 5, "the candidates are the tenant's own devices");
        }
    }

    @Test(description = "21636-T03 BDE-AC-007 UT-09: an absent or empty list changes nothing and costs no lookups")
    public void testAbsentOrEmptyListCostsNoLookups() throws Exception {
        PaginationResult baseline = usage("2026-01-01 00:00:00", "2026-06-30 23:59:59");
        Assert.assertEquals(service.lookupCalls.size(), 0);
        service.cache = new InMemoryBillingCache();
        service.setList("[]");
        PaginationResult empty = usage("2026-01-01 00:00:00", "2026-06-30 23:59:59");
        Assert.assertEquals(service.lookupCalls.size(), 0, "no serial lookup for an empty list");
        Assert.assertEquals(empty.getTotalCost(), baseline.getTotalCost());
        Assert.assertEquals(empty.getTotalDeviceCount(), baseline.getTotalDeviceCount());
        Assert.assertEquals(entries(empty).size(), entries(baseline).size());
    }

    @Test(description = "21636-T03 BDE-AC-008 UT-10: an unreadable list or a failed batch fails the request, "
            + "computes and caches nothing, and the next valid request succeeds")
    public void testUnreadableListOrFailedBatchFailsTheRequest() throws Exception {
        InMemoryBillingCache cache = new InMemoryBillingCache();
        service.cache = cache;
        for (String bad : new String[]{"not json", "{\"a\":1}", "[1]"}) {
            service.setList(bad);
            assertFails("stored value " + bad);
        }
        service.setList(null);
        service.readFailure = new MetadataManagementException("read failed");
        assertFails("metadata read failure");
        service.readFailure = null;

        service.setList("[\"SN-B\"]");
        List<Device> many = new ArrayList<>();
        for (int id = 1; id <= 1200; id++) {
            many.addAll(devices(id));
        }
        service.candidates = many;
        for (int failing = 1; failing <= 3; failing++) {
            service.lookupCalls.clear();
            service.failLookupOnCall = failing;
            assertFails("batch " + failing);
            Assert.assertEquals(service.lookupCalls.size(), failing);
        }
        Assert.assertEquals(service.calculations, 0, "no calculation from a partial lookup");
        Assert.assertEquals(cache.writes, 0, "nothing cached");

        service.failLookupOnCall = -1;
        service.candidates = devices(1, 2);
        PaginationResult next = usage("2026-01-01 00:00:00", "2026-06-30 23:59:59");
        Assert.assertEquals(next.getTotalDeviceCount(), 1.0);
    }

    private void assertFails(String what) {
        try {
            usage("2026-01-01 00:00:00", "2026-06-30 23:59:59");
            Assert.fail("The request must fail: " + what);
        } catch (DeviceManagementException expected) {
            // expected
        }
    }

    @Test(description = "21636-T03 BDE-AC-008: a cached result does not hide an unreadable list")
    public void testCachedResultDoesNotHideAnUnreadableList() throws Exception {
        usage("2026-01-01 00:00:00", "2026-06-30 23:59:59");
        service.setList("not json");
        assertFails("unreadable list with a cached result for the empty digest");
    }

    @Test(description = "21636-T03 BDE-AC-017 UT-11: 1,200 distinct IDs over three periods are looked up in at most "
            + "three batches, once each, and the candidate queries are unchanged")
    public void testBatchesAreDeduplicatedAcrossPeriods() throws Exception {
        service.setList("[\"SN-B\"]");
        List<Device> many = new ArrayList<>();
        for (int id = 1; id <= 1200; id++) {
            many.addAll(devices(id));
        }
        many.addAll(devices(1, 2, 3)); // the same devices repeated inside one candidate list
        service.candidates = many;
        PaginationResult result = usage("2024-01-01 00:00:00", "2026-06-30 23:59:59");
        Assert.assertEquals(service.periods.size(), 3, "three periods, one candidate query set each");
        Assert.assertTrue(service.lookupCalls.size() <= 3, "batches: " + service.lookupCalls.size());
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (List<Integer> batch : service.lookupCalls) {
            Assert.assertTrue(batch.size() <= 500);
            for (Integer id : batch) {
                Assert.assertTrue(seen.add(id), "device " + id + " looked up twice");
            }
        }
        Assert.assertEquals(seen.size(), 1200);
        Assert.assertNotNull(result);
    }

    // ---------------------------------------------------------------------------------------------------------
    // Cache: BDE-AC-011 (UT-13), BDE-AC-012 (UT-14), BDE-AC-021 (UT-22) with the real billing cache
    // ---------------------------------------------------------------------------------------------------------

    private void useRealCache() {
        DeviceManagerUtil.getBillingCache();
        service.cache = BillingCacheManagerImpl.getInstance();
        DeviceManagerUtil.removeBillingCache();
    }

    @Test(description = "21636-T04 BDE-AC-011 UT-13: a change of the list is reflected for a cached range, also after "
            + "a DELETE that clears nothing")
    public void testListChangesAreReflectedForCachedRanges() throws Exception {
        useRealCache();
        String from = "2026-01-01 00:00:00";
        String to = "2026-06-30 23:59:59";
        Assert.assertEquals(usage(from, to).getTotalDeviceCount(), 2.0);   // cached under the empty digest

        // (1) PUT ["SN-B"] clears the cache
        service.setList("[\"SN-B\"]");
        DeviceManagerUtil.removeBillingCache();
        Assert.assertEquals(usage(from, to).getTotalDeviceCount(), 1.0);
        Assert.assertEquals(usage(from, to).getTotalDeviceCount(), 1.0);   // served from the cache

        // (2) DELETE removes the key and clears nothing: the excluded result is still cached
        service.setList(null);
        Assert.assertEquals(usage(from, to).getTotalDeviceCount(), 2.0, "after the DELETE");

        // (3) PUT ["SN-B"], then PUT []
        service.setList("[\"SN-B\"]");
        DeviceManagerUtil.removeBillingCache();
        Assert.assertEquals(usage(from, to).getTotalDeviceCount(), 1.0);
        service.setList("[]");
        DeviceManagerUtil.removeBillingCache();
        Assert.assertEquals(usage(from, to).getTotalDeviceCount(), 2.0);
    }

    @Test(description = "21636-T04 BDE-AC-012 UT-14: a request in progress cannot store its old result under the new "
            + "list")
    public void testRequestInProgressCannotStoreUnderTheNewList() throws Exception {
        useRealCache();
        final String from = "2026-01-01 00:00:00";
        final String to = "2026-06-30 23:59:59";
        service.setList("[]");
        service.calculationEntered = new CountDownLatch(1);
        service.calculationRelease = new CountDownLatch(1);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<PaginationResult> first = executor.submit(() -> {
                PrivilegedCarbonContext.startTenantFlow();
                try {
                    PrivilegedCarbonContext.getThreadLocalCarbonContext().setTenantDomain(
                            MultitenantConstants.SUPER_TENANT_DOMAIN_NAME);
                    PrivilegedCarbonContext.getThreadLocalCarbonContext().setTenantId(
                            MultitenantConstants.SUPER_TENANT_ID);
                    return usage(from, to);
                } finally {
                    PrivilegedCarbonContext.endTenantFlow();
                }
            });
            Assert.assertTrue(service.calculationEntered.await(10, TimeUnit.SECONDS),
                    "the first request is running" + (first.isDone() ? ": " + describeFailure(first) : ""));

            // the list is saved while the first request is calculating
            service.setList("[\"SN-B\"]");
            DeviceManagerUtil.removeBillingCache();
            service.calculationEntered = null;
            service.calculationRelease.countDown();
            PaginationResult firstResult = first.get(30, TimeUnit.SECONDS);
            Assert.assertEquals(firstResult.getTotalDeviceCount(), 2.0, "the first request used the list it read");

            PaginationResult later = usage(from, to);
            Assert.assertEquals(later.getTotalDeviceCount(), 1.0, "the later request must not get the old result");
        } finally {
            executor.shutdownNow();
        }
    }

    private static String describeFailure(Future<PaginationResult> future) {
        try {
            future.get();
            return "finished without waiting";
        } catch (Exception e) {
            return String.valueOf(e.getCause() != null ? e.getCause() : e);
        }
    }

    @Test(description = "21636-T04 BDE-AC-021 UT-22: ranges that differ only in the end date are cached separately")
    public void testRangesWithDifferentEndDatesAreCachedSeparately() throws Exception {
        useRealCache();
        service.setList("[\"SN-B\"]");
        PaginationResult r1 = usage("2026-01-01 00:00:00", "2026-03-31 23:59:59");
        int calculationsAfterR1 = service.calculations;
        PaginationResult r2 = usage("2026-01-01 00:00:00", "2026-06-30 23:59:59");
        Assert.assertTrue(service.calculations > calculationsAfterR1, "R2 is calculated, not served as R1");
        Assert.assertNotSame(r1, r2);
        Assert.assertEquals(entries(r1).get(0).getEndDate(), Timestamp.valueOf("2026-03-31 23:59:59").toString());
        Assert.assertEquals(entries(r2).get(0).getEndDate(), Timestamp.valueOf("2026-06-30 23:59:59").toString());

        int calculationsAfterR2 = service.calculations;
        PaginationResult r1Again = usage("2026-01-01 00:00:00", "2026-03-31 23:59:59");
        Assert.assertEquals(service.calculations, calculationsAfterR2, "the second R1 request is served from cache");
        Assert.assertEquals(entries(r1Again).get(0).getEndDate(),
                Timestamp.valueOf("2026-03-31 23:59:59").toString());
    }

    @Test(description = "21636-T04: the order, case and padding of the list do not split the cache")
    public void testEqualListsShareTheCacheEntry() throws Exception {
        useRealCache();
        service.setList("[\"SN-B\", \"SN-A\"]");
        usage("2026-01-01 00:00:00", "2026-06-30 23:59:59");
        int calculations = service.calculations;
        service.setList("[\" sn-a\", \"sn-b \"]");
        usage("2026-01-01 00:00:00", "2026-06-30 23:59:59");
        Assert.assertEquals(service.calculations, calculations, "the second request is a cache hit");
    }

    private void recreateBillingCache(int expirySeconds) throws Exception {
        DeviceConfigurationManager.getInstance().getDeviceManagementConfig()
                .getBillingCacheConfiguration().setExpiryTime(expirySeconds);
        java.lang.reflect.Method getCacheManager = DeviceManagerUtil.class.getDeclaredMethod("getCacheManager");
        getCacheManager.setAccessible(true);
        Object manager = getCacheManager.invoke(null);
        if (manager == null) {
            throw new IllegalStateException("billing cache manager is not available");
        }
        try {
            manager.getClass().getMethod("removeCache", String.class).invoke(manager, "BILLING_CACHE");
        } catch (java.lang.reflect.InvocationTargetException ignored) {
            // The cache may not exist yet on the first run of this helper.
        }
        java.lang.reflect.Field initialized = DeviceManagerUtil.class.getDeclaredField("isBillingCacheInitialized");
        initialized.setAccessible(true);
        initialized.setBoolean(null, false);
        DeviceManagerUtil.initializeBillingCache();
        service.cache = BillingCacheManagerImpl.getInstance();
        DeviceManagerUtil.removeBillingCache();
    }

    @Test(description = "21636-T04 BDE-AC-023 UT-24: a newly reported serial that matches the list is excluded after "
            + "the cache entry expires, while the list itself stays unchanged")
    public void testNewlyReportedSerialIsExcludedAfterCacheExpiry() throws Exception {
        recreateBillingCache(2);
        try {
            service.candidates = devices(1);
            service.serials.remove(1);
            service.setList("[\"ABC123\"]");
            String from = "2026-01-01 00:00:00";
            String to = "2027-01-10 23:59:59";

            PaginationResult initial = usage(from, to);
            Assert.assertEquals(entries(initial).size(), 3, "P1, P2 and the full-range entry");
            Assert.assertEquals(entries(initial).get(0).getDeviceCount(), 1, "initial P1 counts the device");
            Assert.assertEquals(entries(initial).get(1).getDeviceCount(), 1, "initial P2 counts the device");
            Assert.assertEquals(ids(entries(initial).get(0).getDevice()), Collections.singletonList(1));
            Assert.assertEquals(ids(entries(initial).get(1).getDevice()), Collections.singletonList(1));
            Assert.assertTrue(ids(entries(initial).get(2).getDevice()).contains(1), "initial aggregate includes the device");

            service.serials.put(1, Collections.singletonList("ABC123"));
            int calculationsAfterInitial = service.calculations;
            PaginationResult warm = usage(from, to);
            Assert.assertEquals(service.calculations, calculationsAfterInitial, "warm request is a cache hit");
            Assert.assertEquals(entries(warm).get(0).getDeviceCount(), 1, "warm: cached result may still count the device");
            Assert.assertEquals("[\"ABC123\"]", service.storedList);

            // Carbon expires entries in a cleanup task (every 30 s). Wait past the 2 s expiry, then run that
            // expiry routine so the cold request is not served from the warm entry. Do not read the cache while
            // waiting: an access would refresh the accessed-expiry timestamp.
            Thread.sleep(3000);
            Object billingCache = DeviceManagerUtil.getBillingCache();
            java.lang.reflect.Method runCacheExpiry = billingCache.getClass().getDeclaredMethod("runCacheExpiry");
            runCacheExpiry.setAccessible(true);
            runCacheExpiry.invoke(billingCache);
            PaginationResult cold = usage(from, to);
            Assert.assertTrue(service.calculations > calculationsAfterInitial, "cold request recalculates after expiry");
            Assert.assertEquals(cold.getTotalDeviceCount(), 0.0, "cold: the newly reported serial is excluded");
            Assert.assertEquals(cold.getTotalCost(), 0.0);
            for (BillingResponse entry : entries(cold)) {
                Assert.assertEquals(entry.getDeviceCount(), 0, "period or aggregate");
                Assert.assertTrue(entry.getDevice() == null || entry.getDevice().isEmpty(), "detail");
            }
            Assert.assertEquals("[\"ABC123\"]", service.storedList);
        } finally {
            recreateBillingCache(0);
        }
    }
}
