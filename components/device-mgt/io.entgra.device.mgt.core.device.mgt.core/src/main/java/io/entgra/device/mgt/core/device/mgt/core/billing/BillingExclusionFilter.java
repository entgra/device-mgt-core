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

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Finds the billing candidates that carry an excluded serial and removes them (ticket 21636).
 * <p>
 * The serial of every distinct candidate device is read once, in batches, and a device is excluded when any of its
 * serial rows matches the list. A device without a serial row, or with only a blank or {@code unknown} serial,
 * is never excluded. A failure of any batch fails the whole request: a partial lookup is never used.
 */
public final class BillingExclusionFilter {

    /**
     * The largest number of device IDs in one serial lookup.
     */
    public static final int LOOKUP_BATCH_SIZE = 500;

    private BillingExclusionFilter() {
        throw new AssertionError();
    }

    /**
     * Reads the serial rows of a batch of devices.
     */
    public interface SerialLookup {

        /**
         * @param deviceIds at most {@link #LOOKUP_BATCH_SIZE} distinct device IDs
         * @return the serial values by device ID, with no entry for a device without a serial row
         * @throws DeviceManagementDAOException if the lookup fails
         */
        Map<Integer, List<String>> findSerials(List<Integer> deviceIds) throws DeviceManagementDAOException;
    }

    /**
     * Finds the IDs of the candidates to leave out.
     *
     * @param candidatesPerPeriod the candidate list of every billing period
     * @param excludedSerials     the normalized serials of the exclusion list
     * @param lookup              the serial lookup
     * @return the IDs of the devices that carry at least one excluded serial
     * @throws DeviceManagementException if any lookup batch fails
     */
    public static Set<Integer> findExcludedDeviceIds(List<List<Device>> candidatesPerPeriod,
                                                     Set<String> excludedSerials, SerialLookup lookup)
            throws DeviceManagementException {
        Set<Integer> excluded = new HashSet<>();
        if (excludedSerials == null || excludedSerials.isEmpty()) {
            return excluded;
        }
        Set<Integer> distinctIds = new LinkedHashSet<>();
        for (Collection<Device> candidates : candidatesPerPeriod) {
            for (Device device : candidates) {
                distinctIds.add(device.getId());
            }
        }
        List<Integer> batch = new ArrayList<>(LOOKUP_BATCH_SIZE);
        for (Integer id : distinctIds) {
            batch.add(id);
            if (batch.size() == LOOKUP_BATCH_SIZE) {
                collectExcluded(batch, excludedSerials, lookup, excluded);
                batch = new ArrayList<>(LOOKUP_BATCH_SIZE);
            }
        }
        if (!batch.isEmpty()) {
            collectExcluded(batch, excludedSerials, lookup, excluded);
        }
        return excluded;
    }

    private static void collectExcluded(List<Integer> batch, Set<String> excludedSerials, SerialLookup lookup,
                                        Set<Integer> excluded) throws DeviceManagementException {
        Map<Integer, List<String>> found;
        try {
            found = lookup.findSerials(batch);
        } catch (DeviceManagementDAOException e) {
            throw new DeviceManagementException("Error occurred while reading the device serial numbers for the "
                    + "billing exclusion list", e);
        }
        if (found == null) {
            throw new DeviceManagementException("The device serial lookup returned no result for the billing "
                    + "exclusion list");
        }
        for (Map.Entry<Integer, List<String>> entry : found.entrySet()) {
            if (entry.getValue() == null) {
                continue;
            }
            for (String serial : entry.getValue()) {
                String normalized = BillingExclusionList.normalizeSerial(serial);
                if (normalized != null && excludedSerials.contains(normalized)) {
                    excluded.add(entry.getKey());
                    break;
                }
            }
        }
    }

    /**
     * Removes the excluded devices from a candidate list, keeping the order of the others.
     *
     * @return the same list when nothing is excluded, a new list otherwise. The input is not changed.
     */
    public static List<Device> retain(List<Device> candidates, Set<Integer> excludedDeviceIds) {
        if (excludedDeviceIds == null || excludedDeviceIds.isEmpty()) {
            return candidates;
        }
        List<Device> retained = new ArrayList<>(candidates.size());
        for (Device device : candidates) {
            if (!excludedDeviceIds.contains(device.getId())) {
                retained.add(device);
            }
        }
        return retained;
    }
}
