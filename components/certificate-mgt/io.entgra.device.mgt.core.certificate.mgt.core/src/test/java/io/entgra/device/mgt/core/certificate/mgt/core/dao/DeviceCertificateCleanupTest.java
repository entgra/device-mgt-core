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

package io.entgra.device.mgt.core.certificate.mgt.core.dao;

import org.h2.jdbcx.JdbcDataSource;
import org.testng.Assert;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.AfterClass;
import javax.sql.DataSource;
import org.powermock.reflect.Whitebox;
import org.testng.annotations.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Synthetic persistence coverage for DCC-AC-001/003/004/005 and 13243-T02. */
public class DeviceCertificateCleanupTest {
    private JdbcDataSource dataSource;
    private DataSource previousDataSource;

    @BeforeClass
    public void captureFactory() {
        previousDataSource = Whitebox.getInternalState(CertificateManagementDAOFactory.class, "dataSource");
    }

    @AfterClass(alwaysRun = true)
    public void restoreFactory() {
        if (previousDataSource != null) {
            CertificateManagementDAOFactory.init(previousDataSource);
        }
    }


    @BeforeMethod
    public void setup() throws Exception {
        dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:certificateCleanup;DB_CLOSE_DELAY=-1");
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("DROP TABLE IF EXISTS DM_DEVICE_CERTIFICATE");
            statement.execute("CREATE TABLE DM_DEVICE_CERTIFICATE "
                    + "(SERIAL_NUMBER VARCHAR(100), TENANT_ID INT, DEVICE_IDENTIFIER VARCHAR(100))");
        }
        CertificateManagementDAOFactory.init(dataSource);
    }

    private void insert(String serial, int tenant, String identifier) throws Exception {
        try (Connection connection = dataSource.getConnection(); PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO DM_DEVICE_CERTIFICATE VALUES (?, ?, ?)")) {
            statement.setString(1, serial);
            statement.setInt(2, tenant);
            statement.setString(3, identifier);
            statement.executeUpdate();
        }
    }

    private int count() throws Exception {
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery("SELECT COUNT(*) FROM DM_DEVICE_CERTIFICATE")) {
            rows.next();
            return rows.getInt(1);
        }
    }

    @Test(description = "UT-01/03/04 DCC-AC-001/003/004 exact tenant/device all-match cleanup")
    public void removesOnlyAllExactOwnedRows() throws Exception {
        insert("a", 7, "dev-1");
        insert("b", 7, "dev-1");
        insert("near", 7, "dev-10");
        insert("prefix", 7, "prefix-dev-1");
        insert("tenant", 8, "dev-1");
        insert("unassociated", 7, null);
        CertificateManagementDAOFactory.beginTransaction();
        try {
            List<String> removed = CertificateManagementDAOFactory.getCertificateDAO()
                    .removeCertificatesForDevice("dev-1", 7);
            Assert.assertEquals(removed.size(), 2);
            Assert.assertTrue(removed.containsAll(Arrays.asList("a", "b")));
            CertificateManagementDAOFactory.getConnection().commit();
        } finally {
            CertificateManagementDAOFactory.closeConnection();
        }
        Assert.assertEquals(count(), 4);
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery("SELECT SERIAL_NUMBER FROM DM_DEVICE_CERTIFICATE")) {
            java.util.Set<String> retained = new java.util.HashSet<>();
            while (rows.next()) {
                retained.add(rows.getString(1));
            }
            Assert.assertEquals(retained, new java.util.HashSet<>(Arrays.asList(
                    "near", "prefix", "tenant", "unassociated")));
        }
    }

    @Test(description = "UT-05 DCC-AC-005 absent and blank associations are no-op")
    public void missingAssociationIsNoOp() throws Exception {
        insert("null", 7, null);
        insert("empty", 7, "");
        insert("blank", 7, "  ");
        CertificateManagementDAOFactory.beginTransaction();
        try {
            CertificateDAO dao = CertificateManagementDAOFactory.getCertificateDAO();
            Assert.assertEquals(dao.removeCertificatesForDevice("missing", 7), Collections.emptyList());
            Assert.assertEquals(dao.removeCertificatesForDevice("  ", 7), Collections.emptyList());
            CertificateManagementDAOFactory.getConnection().commit();
        } finally {
            CertificateManagementDAOFactory.closeConnection();
        }
        Assert.assertEquals(count(), 3);
    }

    @Test(description = "UT-03 DCC-AC-003 wildcard characters are literal association values")
    public void identifierIsNotALikePattern() throws Exception {
        insert("literal", 7, "dev_%");
        insert("other", 7, "dev-1");
        CertificateManagementDAOFactory.beginTransaction();
        try {
            Assert.assertEquals(CertificateManagementDAOFactory.getCertificateDAO()
                    .removeCertificatesForDevice("dev_%", 7), Collections.singletonList("literal"));
            CertificateManagementDAOFactory.getConnection().commit();
        } finally {
            CertificateManagementDAOFactory.closeConnection();
        }
        Assert.assertEquals(count(), 1);
    }
}
