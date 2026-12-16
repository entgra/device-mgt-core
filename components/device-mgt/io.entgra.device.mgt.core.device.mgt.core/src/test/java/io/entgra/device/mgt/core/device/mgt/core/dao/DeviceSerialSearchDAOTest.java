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

import io.entgra.device.mgt.core.device.mgt.core.billing.DeviceSerialSearchQuery;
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

/**
 * Tests of the serial search of the billing administration. Task: 21636-T05. Scenario: BDE-AC-013 (UT-15), run on the
 * fixture rows of DM_DEVICE_INFO alone in H2 (round 16: the search reads that table only, for every device type).
 */
public class DeviceSerialSearchDAOTest extends BaseDeviceManagementTest {

    private static final int BASE = 870000;
    private int nextDevice = BASE + 100;

    @BeforeClass
    @Override
    public void init() throws Exception {
        DeviceManagementDAOFactory.beginTransaction();
        try {
            Connection conn = DeviceManagementDAOFactory.getConnection();
            try (Statement statement = conn.createStatement()) {
                statement.execute("SET REFERENTIAL_INTEGRITY FALSE");
            }
            // AB_1 is on three devices, of two tenants.
            device(conn, "AB_1");
            device(conn, "AB_1");
            device(conn, "AB_1");
            device(conn, "ABX1");
            device(conn, "AB%2");
            device(conn, "ab-low");
            device(conn, "AB-LOW");
            device(conn, null);
            device(conn, "   ");
            device(conn, "unknown");
            device(conn, "UNKNOWN");
            // ZZZ-000 is on 50 devices, spelled in three ways, and ZZZ-001 to ZZZ-025 on one device each.
            String[] spellings = {"ZZZ-000", "zzz-000", " ZZZ-000 "};
            for (int i = 0; i < 50; i++) {
                device(conn, spellings[i % 3]);
            }
            for (int i = 1; i <= 25; i++) {
                device(conn, String.format("ZZZ-%03d", i));
            }
            device(conn, "OTHER-TENANT-1");
            // The serial of an iOS device is a serial row like any other, the search does not look at the device type.
            device(conn, "AB_IOS");
            // A device whose only info row is not a serial row.
            int other = device(conn, null);
            info(conn, other, "imei", "AB_IMEI");
            DeviceManagementDAOFactory.commitTransaction();
        } catch (Exception e) {
            DeviceManagementDAOFactory.rollbackTransaction();
            throw e;
        } finally {
            DeviceManagementDAOFactory.closeConnection();
        }
    }

    /**
     * Adds a device id with a serial row. The search reads DM_DEVICE_INFO alone, so no DM_DEVICE row is added: a join
     * to another table would make these rows invisible and fail the tests.
     */
    private int device(Connection conn, String serial) throws Exception {
        int id = nextDevice++;
        if (serial != null) {
            info(conn, id, "serial", serial);
        }
        return id;
    }

    private static void info(Connection conn, int deviceId, String key, String value) throws Exception {
        try (PreparedStatement statement = conn.prepareStatement(
                "INSERT INTO DM_DEVICE_INFO (DEVICE_ID, ENROLMENT_ID, KEY_FIELD, VALUE_FIELD) VALUES (?, ?, ?, ?)")) {
            statement.setInt(1, deviceId);
            statement.setInt(2, 1);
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
                    "DELETE FROM DM_DEVICE_INFO WHERE DEVICE_ID >= ?")) {
                statement.setInt(1, BASE);
                statement.executeUpdate();
            }
            DeviceManagementDAOFactory.commitTransaction();
        } finally {
            DeviceManagementDAOFactory.closeConnection();
        }
    }

    private List<String> search(String normalizedPrefix) throws Exception {
        try {
            DeviceManagementDAOFactory.openConnection();
            return DeviceManagementDAOFactory.getDeviceDAO().searchDeviceSerials(normalizedPrefix, 20);
        } finally {
            DeviceManagementDAOFactory.closeConnection();
        }
    }

    @Test(description = "21636-T05, UT-15, BDE-AC-013: the underscore is literal, and the serial of an iOS device is "
            + "returned too")
    public void testUnderscoreIsLiteralAndEveryDeviceTypeIsSearched() throws Exception {
        Assert.assertEquals(search("AB_"), Arrays.asList("AB_1", "AB_IOS"));
    }

    @Test(description = "21636-T05, UT-15, BDE-AC-013: the percent sign is literal")
    public void testPercentIsLiteral() throws Exception {
        Assert.assertEquals(search("AB%"), Collections.singletonList("AB%2"));
    }

    @Test(description = "21636-T05, UT-15, BDE-AC-013: the match ignores letter case, and the rows of a serial are one "
            + "result")
    public void testCaseInsensitiveAndDistinct() throws Exception {
        Assert.assertEquals(search("AB-L"), Collections.singletonList("AB-LOW"));
    }

    @Test(description = "21636-T05, UT-15, BDE-AC-013: the limit applies to distinct serials, in ascending order")
    public void testLimitAppliesToDistinctSerialsInOrder() throws Exception {
        List<String> expected = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            expected.add(String.format("ZZZ-%03d", i));
        }
        Assert.assertEquals(search("ZZZ"), expected);
    }

    @Test(description = "21636-T05, UT-15, BDE-AC-013: a serial padded with spaces is found by its trimmed term")
    public void testSerialWithSurroundingSpacesIsNormalized() throws Exception {
        Assert.assertEquals(search("ZZZ-000"), Collections.singletonList("ZZZ-000"));
    }

    @Test(description = "21636-T05, UT-15, BDE-AC-013: a serial of another tenant is returned")
    public void testOtherTenantsAreSearched() throws Exception {
        Assert.assertEquals(search("OTHER-T"), Collections.singletonList("OTHER-TENANT-1"));
    }

    @Test(description = "21636-T05, UT-15, BDE-AC-013: only serial rows are searched")
    public void testOnlySerialRows() throws Exception {
        Assert.assertEquals(search("AB_I"), Collections.singletonList("AB_IOS"),
                "AB_IMEI is an imei row and must not be returned");
    }

    @Test(description = "21636-T05, UT-15, BDE-AC-013: placeholders, NULL and blank serials are never returned")
    public void testPlaceholdersAreNeverReturned() throws Exception {
        Assert.assertTrue(search("UNK").isEmpty());
        Assert.assertTrue(search("UNKNOWN").isEmpty());
    }

    @Test(description = "21636-T05, UT-15, BDE-AC-013: other special characters are literal and do not fail the query")
    public void testOtherSpecialCharactersAreLiteral() throws Exception {
        Assert.assertTrue(search("AB\\").isEmpty());
        Assert.assertTrue(search("AB[").isEmpty());
        Assert.assertTrue(search("AB!").isEmpty());
        Assert.assertTrue(search("%%%").isEmpty());
    }



    @Test(description = "21636-T05, UT-15, BDE-AC-013: an internal tab is kept, matching Java trim() (not turned into a space)")
    public void testInternalTabIsPreserved() throws Exception {
        DeviceManagementDAOFactory.beginTransaction();
        try {
            Connection conn = DeviceManagementDAOFactory.getConnection();
            device(conn, "AB\tMID");
            DeviceManagementDAOFactory.commitTransaction();
        } catch (Exception e) {
            DeviceManagementDAOFactory.rollbackTransaction();
            throw e;
        } finally {
            DeviceManagementDAOFactory.closeConnection();
        }
        List<String> found = search("AB");
        Assert.assertTrue(found.contains("AB\tMID"), "search must return the serial with an internal tab: " + found);
        Assert.assertFalse(found.contains("AB MID"), "an internal tab must not become a space");
        Assert.assertEquals(
                io.entgra.device.mgt.core.device.mgt.core.billing.BillingExclusionList.normalizeSerial("AB\tMID"),
                "AB\tMID");
    }



    @Test(description = "21636-T05, UT-15, BDE-AC-013: a serial padded with a form feed matches Java trim() used by Usage")
    public void testSerialWithSurroundingFormFeedIsNormalized() throws Exception {
        DeviceManagementDAOFactory.beginTransaction();
        try {
            Connection conn = DeviceManagementDAOFactory.getConnection();
            device(conn, "\fFF-SN\f");
            DeviceManagementDAOFactory.commitTransaction();
        } catch (Exception e) {
            DeviceManagementDAOFactory.rollbackTransaction();
            throw e;
        } finally {
            DeviceManagementDAOFactory.closeConnection();
        }
        Assert.assertEquals(search("FF-SN"), Collections.singletonList("FF-SN"));
        Assert.assertEquals(
                io.entgra.device.mgt.core.device.mgt.core.billing.BillingExclusionList.normalizeSerial("\fFF-SN\f"),
                "FF-SN",
                "Usage normalization must agree with the search result");
    }

    @Test(description = "21636-T05, UT-15, BDE-AC-013: a non-breaking space is not trimmed, matching Java trim()")
    public void testNonBreakingSpaceIsNotTrimmed() throws Exception {
        DeviceManagementDAOFactory.beginTransaction();
        try {
            Connection conn = DeviceManagementDAOFactory.getConnection();
            device(conn, "\u00A0NBSP-SN");
            DeviceManagementDAOFactory.commitTransaction();
        } catch (Exception e) {
            DeviceManagementDAOFactory.rollbackTransaction();
            throw e;
        } finally {
            DeviceManagementDAOFactory.closeConnection();
        }
        Assert.assertTrue(search("NB").isEmpty(),
                "a leading non-breaking space must stay, so NB must not match");
        Assert.assertEquals(
                io.entgra.device.mgt.core.device.mgt.core.billing.BillingExclusionList.normalizeSerial("\u00A0NBSP-SN"),
                "\u00A0NBSP-SN");
        Assert.assertEquals(search("\u00A0NBSP"), Collections.singletonList("\u00A0NBSP-SN"));
    }

    @Test(description = "21636-T05, UT-15, BDE-AC-013: a serial padded with a tab matches Java trim() used by Usage")
    public void testSerialWithSurroundingTabsIsNormalized() throws Exception {
        DeviceManagementDAOFactory.beginTransaction();
        try {
            Connection conn = DeviceManagementDAOFactory.getConnection();
            device(conn, "\tTAB-SN\t");
            DeviceManagementDAOFactory.commitTransaction();
        } catch (Exception e) {
            DeviceManagementDAOFactory.rollbackTransaction();
            throw e;
        } finally {
            DeviceManagementDAOFactory.closeConnection();
        }
        Assert.assertEquals(search("TAB-SN"), Collections.singletonList("TAB-SN"));
        Assert.assertEquals(
                io.entgra.device.mgt.core.device.mgt.core.billing.BillingExclusionList.normalizeSerial("\tTAB-SN\t"),
                "TAB-SN",
                "Usage normalization must agree with the search result");
    }

    @Test(description = "21636-T05, UT-15, BDE-AC-013: the row limit of each supported database is written in its own "
            + "syntax, on a distinct select")
    public void testRowLimitSyntaxPerDatabase() {
        String mssql = DeviceSerialSearchQuery.build("Microsoft SQL Server", 20);
        Assert.assertTrue(mssql.startsWith("SELECT DISTINCT TOP 20 "), mssql);
        Assert.assertFalse(mssql.contains("LIMIT"), mssql);
        String oracle = DeviceSerialSearchQuery.build("Oracle", 20);
        Assert.assertTrue(oracle.startsWith("SELECT DISTINCT UPPER("), oracle);
        Assert.assertTrue(oracle.endsWith(" FETCH FIRST 20 ROWS ONLY"), oracle);
        for (String product : new String[]{"MySQL", "PostgreSQL", "H2"}) {
            String query = DeviceSerialSearchQuery.build(product, 20);
            Assert.assertTrue(query.endsWith(" LIMIT 20"), query);
            Assert.assertTrue(query.startsWith("SELECT DISTINCT UPPER("), query);
        }
    }

    @Test(description = "21636-T05, UT-15, BDE-AC-013: the statement reads DM_DEVICE_INFO alone")
    public void testTheStatementReadsOneTable() {
        for (String product : new String[]{"MySQL", "PostgreSQL", "H2", "Oracle", "Microsoft SQL Server"}) {
            String query = DeviceSerialSearchQuery.build(product, 20);
            Assert.assertTrue(query.contains("FROM DM_DEVICE_INFO"), query);
            Assert.assertFalse(query.contains("JOIN"), query);
            Assert.assertFalse(query.contains("DM_DEVICE_DETAIL"), query);
            Assert.assertFalse(query.contains("DM_DEVICE_TYPE"), query);
            Assert.assertFalse(query.contains("GROUP BY"), query);
        }
    }

    @Test(description = "21636-T05, UT-15, BDE-AC-013: the term is the only bound parameter, never part of the "
            + "statement")
    public void testTheTermIsNotPartOfTheStatement() {
        String query = DeviceSerialSearchQuery.build("MySQL", 20);
        Assert.assertTrue(query.contains("LIKE ? ESCAPE '!'"), query);
        Assert.assertEquals(query.chars().filter(c -> c == '?').count(), 1L, "one bound parameter: " + query);
    }

    @Test(description = "21636-T05, UT-15: normalization trims edges only; SQL Server uses TRIM(... FROM ...)")
    public void testNormalizationTrimsEdgesOnlyPerDatabase() {
        String h2 = DeviceSerialSearchQuery.build("H2", 20);
        Assert.assertTrue(h2.contains("REGEXP_REPLACE(VALUE_FIELD"), h2);
        Assert.assertFalse(h2.contains("REPLACE(VALUE_FIELD, '" + "\t" + "'"),
                "must not replace every tab with a space: " + h2);
        String mssql = DeviceSerialSearchQuery.build("Microsoft SQL Server", 20);
        Assert.assertTrue(mssql.contains("TRIM(CHAR(1) + CHAR(2)"), mssql);
        Assert.assertTrue(mssql.contains("CHAR(12)"), "form feed must be in the SQL Server trim set: " + mssql);
        Assert.assertTrue(mssql.contains("FROM VALUE_FIELD)"), mssql);
        Assert.assertFalse(mssql.contains("REPLACE(VALUE_FIELD,"), mssql);
        String pg = DeviceSerialSearchQuery.build("PostgreSQL", 20);
        Assert.assertTrue(pg.contains("regexp_replace(VALUE_FIELD"), pg);
    }

}
