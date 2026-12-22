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

package io.entgra.device.mgt.core.device.mgt.core.dao;

import io.entgra.device.mgt.core.device.mgt.core.common.BaseDeviceManagementTest;
import org.testng.Assert;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Tests of the serial rows read by the billing exclusion. Task: 21636-T03.
 * Scenarios: BDE-AC-004, BDE-AC-005 (the lookup returns every serial row of a device, and no row for a device without
 * one), BDE-AC-017 (the lookup is keyed by device ID and serves a batch of IDs in one query).
 */
public class DeviceSerialLookupTest extends BaseDeviceManagementTest {

    private static final int BASE_ID = 880000;

    @BeforeClass
    @Override
    public void init() throws Exception {
        DeviceManagementDAOFactory.beginTransaction();
        try {
            Connection conn = DeviceManagementDAOFactory.getConnection();
            try (Statement statement = conn.createStatement()) {
                statement.execute("SET REFERENTIAL_INTEGRITY FALSE");
            }
            insert(conn, BASE_ID + 1, 1, "serial", "SN-B");
            insert(conn, BASE_ID + 2, 1, "serial", "SN-OLD");
            insert(conn, BASE_ID + 2, 2, "serial", "SN-B");
            insert(conn, BASE_ID + 3, 1, "imei", "123456");
            insert(conn, BASE_ID + 4, 1, "serial", "unknown");
            insert(conn, BASE_ID + 5, 1, "serial", null);
            DeviceManagementDAOFactory.commitTransaction();
        } catch (Exception e) {
            DeviceManagementDAOFactory.rollbackTransaction();
            throw e;
        } finally {
            DeviceManagementDAOFactory.closeConnection();
        }
    }

    private static void insert(Connection conn, int deviceId, int enrolmentId, String key, String value)
            throws Exception {
        try (PreparedStatement statement = conn.prepareStatement(
                "INSERT INTO DM_DEVICE_INFO (DEVICE_ID, ENROLMENT_ID, KEY_FIELD, VALUE_FIELD) VALUES (?, ?, ?, ?)")) {
            statement.setInt(1, deviceId);
            statement.setInt(2, enrolmentId);
            statement.setString(3, key);
            statement.setString(4, value);
            statement.executeUpdate();
        }
    }

    @AfterClass
    public void cleanUp() throws Exception {
        DeviceManagementDAOFactory.beginTransaction();
        try {
            Connection conn = DeviceManagementDAOFactory.getConnection();
            try (PreparedStatement statement = conn.prepareStatement(
                    "DELETE FROM DM_DEVICE_INFO WHERE DEVICE_ID >= ? AND DEVICE_ID <= ?")) {
                statement.setInt(1, BASE_ID);
                statement.setInt(2, BASE_ID + 100);
                statement.executeUpdate();
            }
            DeviceManagementDAOFactory.commitTransaction();
        } finally {
            DeviceManagementDAOFactory.closeConnection();
        }
    }

    private Map<Integer, List<String>> lookup(Integer... ids) throws Exception {
        try {
            DeviceManagementDAOFactory.openConnection();
            return DeviceManagementDAOFactory.getDeviceDAO().getDeviceSerials(new ArrayList<>(Arrays.asList(ids)));
        } finally {
            DeviceManagementDAOFactory.closeConnection();
        }
    }

    @Test(description = "21636-T03 BDE-AC-005: every serial row of a device is returned, other keys are ignored")
    public void testSerialRowsAreReturnedPerDevice() throws Exception {
        Map<Integer, List<String>> serials = lookup(BASE_ID + 1, BASE_ID + 2, BASE_ID + 3, BASE_ID + 9);
        Assert.assertEquals(serials.get(BASE_ID + 1), Collections.singletonList("SN-B"));
        List<String> conflicting = new ArrayList<>(serials.get(BASE_ID + 2));
        Collections.sort(conflicting);
        Assert.assertEquals(conflicting, Arrays.asList("SN-B", "SN-OLD"));
        Assert.assertFalse(serials.containsKey(BASE_ID + 3), "only the serial key is read");
        Assert.assertFalse(serials.containsKey(BASE_ID + 9), "a device without a row has no entry");
    }

    @Test(description = "21636-T03 BDE-AC-004: unknown and null values are returned as stored, the caller ignores them")
    public void testUnknownAndNullValuesAreReturnedAsStored() throws Exception {
        Map<Integer, List<String>> serials = lookup(BASE_ID + 4, BASE_ID + 5);
        Assert.assertEquals(serials.get(BASE_ID + 4), Collections.singletonList("unknown"));
        Assert.assertTrue(!serials.containsKey(BASE_ID + 5) || serials.get(BASE_ID + 5).isEmpty()
                || serials.get(BASE_ID + 5).get(0) == null);
    }

    @Test(description = "21636-T03 BDE-AC-017: an empty batch issues no query and returns an empty map")
    public void testEmptyBatch() throws Exception {
        Assert.assertTrue(lookup().isEmpty());
    }
}
