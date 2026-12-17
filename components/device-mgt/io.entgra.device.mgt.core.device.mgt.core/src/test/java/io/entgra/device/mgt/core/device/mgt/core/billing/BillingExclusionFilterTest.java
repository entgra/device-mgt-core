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

package io.entgra.device.mgt.core.device.mgt.core.billing;

import io.entgra.device.mgt.core.device.mgt.common.Device;
import io.entgra.device.mgt.core.device.mgt.common.exceptions.DeviceManagementException;
import io.entgra.device.mgt.core.device.mgt.core.dao.DeviceManagementDAOException;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Tests of the serial lookup and the removal of excluded devices.
 * Task: 21636-T03. Scenarios: BDE-AC-003 (UT-06), BDE-AC-004 (UT-07), BDE-AC-005 (UT-08),
 * BDE-AC-007 (UT-09), BDE-AC-008 (UT-10, lookup part), BDE-AC-017 (UT-11).
 */
public class BillingExclusionFilterTest {

    private static Device device(int id) {
        Device device = new Device();
        device.setId(id);
        device.setDeviceIdentifier("DEV-" + id);
        return device;
    }

    private static List<Device> devices(int... ids) {
        List<Device> list = new ArrayList<>();
        for (int id : ids) {
            list.add(device(id));
        }
        return list;
    }

    private static Set<String> set(String... serials) {
        return new LinkedHashSet<>(Arrays.asList(serials));
    }

    /** Lookup stub that records every call. */
    private static class RecordingLookup implements BillingExclusionFilter.SerialLookup {
        final Map<Integer, List<String>> serials = new HashMap<>();
        final List<List<Integer>> calls = new ArrayList<>();
        int failOnCall = -1;

        @Override
        public Map<Integer, List<String>> findSerials(List<Integer> deviceIds) throws DeviceManagementDAOException {
            calls.add(new ArrayList<>(deviceIds));
            if (calls.size() == failOnCall) {
                throw new DeviceManagementDAOException("batch " + calls.size() + " failed");
            }
            Map<Integer, List<String>> result = new HashMap<>();
            for (Integer id : deviceIds) {
                if (serials.containsKey(id)) {
                    result.put(id, serials.get(id));
                }
            }
            return result;
        }
    }

    @Test(description = "21636-T03 BDE-AC-003 UT-06: every device record carrying an excluded serial is dropped")
    public void testReEnrolledDeviceIsExcludedUnderEveryRecord() throws Exception {
        RecordingLookup lookup = new RecordingLookup();
        lookup.serials.put(1, Collections.singletonList("SN-B"));
        lookup.serials.put(2, Collections.singletonList("sn-b "));
        lookup.serials.put(3, Collections.singletonList("SN-B"));
        lookup.serials.put(4, Collections.singletonList("SN-C"));
        List<List<Device>> periods = new ArrayList<>();
        periods.add(devices(1, 2, 3, 4));

        Set<Integer> excluded = BillingExclusionFilter.findExcludedDeviceIds(periods, set("SN-B"), lookup);
        Assert.assertEquals(excluded, new HashSet<>(Arrays.asList(1, 2, 3)));
        List<Device> retained = BillingExclusionFilter.retain(periods.get(0), excluded);
        Assert.assertEquals(retained.size(), 1);
        Assert.assertEquals(retained.get(0).getId(), 4);
    }

    @Test(description = "21636-T03 BDE-AC-004 UT-07: no serial, unknown serial and no row stay billable")
    public void testNoSerialUnknownAndMissingRowStayBillable() throws Exception {
        RecordingLookup lookup = new RecordingLookup();
        // device 10 (N) has no row at all, device 11 (U) is unknown, device 12 (A) is excluded
        lookup.serials.put(11, Collections.singletonList("unknown"));
        lookup.serials.put(12, Collections.singletonList("SN-A"));
        lookup.serials.put(13, Arrays.asList("", "  "));
        List<List<Device>> periods = Collections.singletonList(devices(10, 11, 12, 13));

        Set<Integer> excluded = BillingExclusionFilter.findExcludedDeviceIds(periods, set("SN-A"), lookup);
        Assert.assertEquals(excluded, Collections.singleton(12));
        Assert.assertEquals(BillingExclusionFilter.retain(periods.get(0), excluded).size(), 3);
    }

    @Test(description = "21636-T03 BDE-AC-005 UT-08: conflicting serial rows exclude the device when any row matches")
    public void testAnyMatchingSerialRowExcludes() throws Exception {
        RecordingLookup lookup = new RecordingLookup();
        lookup.serials.put(20, Arrays.asList("SN-OLD", "SN-B"));
        List<List<Device>> periods = Collections.singletonList(devices(20));
        Assert.assertEquals(BillingExclusionFilter.findExcludedDeviceIds(periods, set("SN-B"), lookup),
                Collections.singleton(20));
        Assert.assertTrue(BillingExclusionFilter.findExcludedDeviceIds(periods, set("SN-X"), lookup).isEmpty());

        RecordingLookup reversed = new RecordingLookup();
        reversed.serials.put(20, Arrays.asList("SN-B", "SN-OLD"));
        Assert.assertEquals(BillingExclusionFilter.findExcludedDeviceIds(periods, set("SN-B"), reversed),
                Collections.singleton(20));
    }

    @Test(description = "21636-T03 BDE-AC-007 UT-09: an empty list issues no serial lookup")
    public void testEmptyListIssuesNoLookup() throws Exception {
        RecordingLookup lookup = new RecordingLookup();
        List<List<Device>> periods = Collections.singletonList(devices(1, 2, 3));
        Set<Integer> excluded = BillingExclusionFilter.findExcludedDeviceIds(periods,
                Collections.<String>emptySet(), lookup);
        Assert.assertTrue(excluded.isEmpty());
        Assert.assertEquals(lookup.calls.size(), 0);
    }

    @Test(description = "21636-T03 BDE-AC-017 UT-11: 1,200 distinct IDs are looked up in three batches, once each")
    public void testBatchingDeduplicatesAcrossPeriodsAndLists() throws Exception {
        RecordingLookup lookup = new RecordingLookup();
        List<List<Device>> periods = new ArrayList<>();
        for (int p = 0; p < 3; p++) {
            List<Device> period = new ArrayList<>();
            // each period holds 800 ids; the ranges overlap so that 1,200 distinct ids appear across the periods
            for (int id = p * 200 + 1; id <= p * 200 + 800; id++) {
                period.add(device(id));
            }
            // the same device repeated inside one candidate list
            period.add(device(p * 200 + 1));
            periods.add(period);
        }
        lookup.serials.put(7, Collections.singletonList("SN-B"));

        Set<Integer> excluded = BillingExclusionFilter.findExcludedDeviceIds(periods, set("SN-B"), lookup);
        Assert.assertEquals(excluded, Collections.singleton(7));
        Assert.assertEquals(lookup.calls.size(), 3);
        Set<Integer> seen = new HashSet<>();
        for (List<Integer> batch : lookup.calls) {
            Assert.assertTrue(batch.size() <= 500, "batch size " + batch.size());
            for (Integer id : batch) {
                Assert.assertTrue(seen.add(id), "device id " + id + " looked up more than once");
            }
        }
        Assert.assertEquals(seen.size(), 1200);
    }

    @Test(description = "21636-T03 BDE-AC-008 UT-10: any failing batch fails the whole request, with no partial result")
    public void testFailedBatchFailsEverything() {
        for (int failing = 1; failing <= 3; failing++) {
            RecordingLookup lookup = new RecordingLookup();
            lookup.failOnCall = failing;
            lookup.serials.put(5, Collections.singletonList("SN-B"));
            List<Device> candidates = new ArrayList<>();
            for (int id = 1; id <= 1200; id++) {
                candidates.add(device(id));
            }
            try {
                BillingExclusionFilter.findExcludedDeviceIds(Collections.singletonList(candidates), set("SN-B"),
                        lookup);
                Assert.fail("Batch " + failing + " failed and the lookup must fail");
            } catch (DeviceManagementException expected) {
                Assert.assertEquals(lookup.calls.size(), failing);
            }
        }
    }

    @Test(description = "21636-T03: retaining keeps the candidate order and does not change the input list")
    public void testRetainKeepsOrder() {
        List<Device> input = devices(3, 1, 2);
        List<Device> retained = BillingExclusionFilter.retain(input, Collections.singleton(1));
        Assert.assertEquals(retained.get(0).getId(), 3);
        Assert.assertEquals(retained.get(1).getId(), 2);
        Assert.assertEquals(input.size(), 3);
        Assert.assertSame(BillingExclusionFilter.retain(input, Collections.<Integer>emptySet()), input);
    }
}
