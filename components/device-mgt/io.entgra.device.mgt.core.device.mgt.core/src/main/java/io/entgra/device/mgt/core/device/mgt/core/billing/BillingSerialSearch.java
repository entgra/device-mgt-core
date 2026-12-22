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

import io.entgra.device.mgt.core.device.mgt.common.exceptions.DeviceManagementException;
import io.entgra.device.mgt.core.device.mgt.core.dao.DeviceManagementDAOException;
import io.entgra.device.mgt.core.device.mgt.core.dao.DeviceManagementDAOFactory;

import java.util.List;

/**
 * The serial search of the billing administration (ticket 21636, BDE-REQ-06): the distinct serials of the devices
 * of every type and every tenant that start with a term, read from the {@code serial} rows of {@code DM_DEVICE_INFO}, which is
 * the table that the exclusion list is matched against at billing time. The access rule and the check of the term are
 * the job of the caller.
 */
public final class BillingSerialSearch {

    /**
     * The shortest term, in characters after trimming.
     */
    public static final int MIN_PREFIX_LENGTH = 3;

    /**
     * The largest number of distinct serials of one response.
     */
    public static final int MAX_RESULTS = 20;

    private BillingSerialSearch() {
    }

    /**
     * Searches the serials.
     *
     * @param normalizedPrefix the trimmed and upper-cased term
     * @param limit            the maximum number of distinct serials
     * @return the normalized serials in ascending order
     * @throws DeviceManagementException if the query fails. Its message does not hold the term.
     */
    public static List<String> search(String normalizedPrefix, int limit)
            throws DeviceManagementException {
        try {
            DeviceManagementDAOFactory.openConnection();
            return DeviceManagementDAOFactory.getDeviceDAO().searchDeviceSerials(normalizedPrefix, limit);
        } catch (DeviceManagementDAOException | java.sql.SQLException e) {
            throw new DeviceManagementException("Error occurred while searching the serials of the devices", e);
        } finally {
            DeviceManagementDAOFactory.closeConnection();
        }
    }
}
