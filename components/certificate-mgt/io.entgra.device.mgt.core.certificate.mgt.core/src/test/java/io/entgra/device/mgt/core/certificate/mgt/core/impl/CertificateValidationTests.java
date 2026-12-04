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

package io.entgra.device.mgt.core.certificate.mgt.core.impl;

import io.entgra.device.mgt.core.certificate.mgt.core.cache.impl.CertificateCacheManagerImpl;
import io.entgra.device.mgt.core.certificate.mgt.core.common.BaseDeviceManagementCertificateTest;
import io.entgra.device.mgt.core.certificate.mgt.core.dao.CertificateDAO;
import io.entgra.device.mgt.core.certificate.mgt.core.dao.CertificateManagementDAOFactory;
import io.entgra.device.mgt.core.certificate.mgt.core.dto.CertificateResponse;
import io.entgra.device.mgt.core.certificate.mgt.core.dto.CertificateValidationResult;
import io.entgra.device.mgt.core.certificate.mgt.core.dto.CertificateValidationResult.Reason;
import io.entgra.device.mgt.core.certificate.mgt.core.exception.CertificateManagementException;
import io.entgra.device.mgt.core.certificate.mgt.core.internal.CertificateManagementDataHolder;
import io.entgra.device.mgt.core.certificate.mgt.core.service.CertificateManagementServiceImpl;
import io.entgra.device.mgt.core.certificate.mgt.core.util.DummyCertificate;
import io.entgra.device.mgt.core.certificate.mgt.core.util.TestUtils;
import org.mockito.Mockito;
import org.testng.Assert;
import org.testng.annotations.AfterClass;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.wso2.carbon.user.api.UserStoreException;
import org.wso2.carbon.user.core.service.RealmService;
import org.wso2.carbon.user.core.tenant.TenantManager;

import java.math.BigInteger;
import java.security.cert.X509Certificate;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Tests for the tenant-free certificate lookup and the certificate validation operation (ticket 21215,
 * CV-AC-001 to CV-AC-007, CV-AC-011, CV-AC-012). Rows are written straight into the H2 DM_DEVICE_CERTIFICATE table so that the tenant
 * and username of each row can be chosen. The realm service is mocked so that the tenant domain lookup (CR-01,
 * CV-FR-007) can be controlled; the data holder's previous realm service is restored after the class.
 */
public class CertificateValidationTests extends BaseDeviceManagementCertificateTest {

    private static final String SPEC_SERIAL = "124380353155528759302";
    private static final long DAY = 24L * 60 * 60 * 1000;

    private static final String SUPER_TENANT_DOMAIN = "carbon.super";
    private static final String TENANT5_DOMAIN = "tenant5.com";

    private CertificateManagementServiceImpl managementService;
    private RealmService previousRealmService;
    private TenantManager tenantManager;

    @BeforeClass
    @Override
    public void init() throws Exception {
        initDataSource();
        CertificateManagementDAOFactory.init(this.getDataSource());
        managementService = CertificateManagementServiceImpl.getInstance();
        previousRealmService = CertificateManagementDataHolder.getInstance().getRealmService();
    }

    @AfterClass
    public void restoreRealmService() {
        CertificateManagementDataHolder.getInstance().setRealmService(previousRealmService);
    }

    @BeforeMethod
    public void mockRealmService() throws Exception {
        tenantManager = Mockito.mock(TenantManager.class);
        Mockito.doReturn(SUPER_TENANT_DOMAIN).when(tenantManager).getDomain(-1234);
        Mockito.doReturn(TENANT5_DOMAIN).when(tenantManager).getDomain(5);
        RealmService realmService = Mockito.mock(RealmService.class);
        Mockito.doReturn(tenantManager).when(realmService).getTenantManager();
        CertificateManagementDataHolder.getInstance().setRealmService(realmService);
    }

    @AfterMethod
    public void cleanup() throws Exception {
        Connection conn = null;
        PreparedStatement stmt = null;
        try {
            conn = getDataSource().getConnection();
            stmt = conn.prepareStatement("DELETE FROM DM_DEVICE_CERTIFICATE WHERE DEVICE_IDENTIFIER = ?");
            stmt.setString(1, "cv-test");
            stmt.executeUpdate();
        } finally {
            TestUtils.cleanupResources(conn, stmt, null);
        }
    }

    private void insertRow(String serialNumber, int tenantId, String username) throws Exception {
        Connection conn = null;
        PreparedStatement stmt = null;
        try {
            conn = getDataSource().getConnection();
            stmt = conn.prepareStatement("INSERT INTO DM_DEVICE_CERTIFICATE "
                    + "(SERIAL_NUMBER, CERTIFICATE, TENANT_ID, USERNAME, DEVICE_IDENTIFIER) VALUES (?, ?, ?, ?, ?)");
            stmt.setString(1, serialNumber);
            stmt.setBytes(2, null);
            stmt.setInt(3, tenantId);
            stmt.setString(4, username);
            stmt.setString(5, "cv-test");
            stmt.executeUpdate();
        } finally {
            TestUtils.cleanupResources(conn, stmt, null);
        }
    }

    private void deleteRows(String serialNumber) throws Exception {
        Connection conn = null;
        PreparedStatement stmt = null;
        try {
            conn = getDataSource().getConnection();
            stmt = conn.prepareStatement("DELETE FROM DM_DEVICE_CERTIFICATE WHERE SERIAL_NUMBER = ?");
            stmt.setString(1, serialNumber);
            stmt.executeUpdate();
        } finally {
            TestUtils.cleanupResources(conn, stmt, null);
        }
    }

    private static X509Certificate certificate(final BigInteger serial, final Date notAfter) {
        return new DummyCertificate() {
            @Override
            public BigInteger getSerialNumber() {
                return serial;
            }

            @Override
            public Date getNotAfter() {
                return notAfter;
            }
        };
    }

    private static X509Certificate current(BigInteger serial) {
        return certificate(serial, new Date(System.currentTimeMillis() + DAY));
    }

    private static X509Certificate expired(BigInteger serial) {
        return certificate(serial, new Date(System.currentTimeMillis() - DAY));
    }

    private List<CertificateResponse> findAcrossTenants(List<String> serials) throws Exception {
        try {
            CertificateManagementDAOFactory.openConnection();
            CertificateDAO certificateDAO = CertificateManagementDAOFactory.getCertificateDAO();
            return certificateDAO.findBySerialAcrossTenants(serials);
        } finally {
            CertificateManagementDAOFactory.closeConnection();
        }
    }

    @Test(description = "DAO: the tenant-free lookup returns serial, tenant id and username of rows in every tenant, "
            + "matching hex values in any case and ignoring other serials")
    public void testFindBySerialAcrossTenants() throws Exception {
        insertRow("11111111111111111", -1234, "admin");
        insertRow("ABCDEF0123", 5, "tenant5user");
        insertRow("22222222222222222", 7, "other");

        List<CertificateResponse> rows = findAcrossTenants(Arrays.asList("11111111111111111", "abcdef0123"));
        Assert.assertEquals(rows.size(), 2);
        for (CertificateResponse row : rows) {
            if ("11111111111111111".equals(row.getSerialNumber())) {
                Assert.assertEquals(row.getTenantId(), -1234);
                Assert.assertEquals(row.getUsername(), "admin");
            } else {
                Assert.assertEquals(row.getSerialNumber(), "ABCDEF0123");
                Assert.assertEquals(row.getTenantId(), 5);
                Assert.assertEquals(row.getUsername(), "tenant5user");
            }
        }
        Assert.assertTrue(findAcrossTenants(Collections.singletonList("33333333333333333")).isEmpty());
        Assert.assertTrue(findAcrossTenants(Collections.<String>emptyList()).isEmpty());
    }

    @Test(description = "CV-AC-001: a registered decimal serial that has not expired is valid with tenant and user")
    public void testValidDecimalSerial() throws Exception {
        insertRow(SPEC_SERIAL, -1234, "admin");
        CertificateValidationResult result = managementService.validateCertificate(current(new BigInteger(SPEC_SERIAL)));
        Assert.assertTrue(result.isValid());
        Assert.assertNull(result.getReason());
        Assert.assertEquals(result.getTenantId(), Integer.valueOf(-1234));
        Assert.assertEquals(result.getTenantDomain(), SUPER_TENANT_DOMAIN);
        Assert.assertEquals(result.getUsername(), "admin");
    }

    @Test(description = "CV-AC-002: a stored hex serial matches in lower and upper case")
    public void testHexSerial() throws Exception {
        BigInteger serial = new BigInteger("6be4a1f03c2d", 16);
        insertRow(serial.toString(16).toLowerCase(Locale.ROOT), -1234, "admin");
        CertificateValidationResult result = managementService.validateCertificate(current(serial));
        Assert.assertTrue(result.isValid());
        Assert.assertEquals(result.getTenantId(), Integer.valueOf(-1234));
        Assert.assertEquals(result.getUsername(), "admin");

        cleanup();
        insertRow(serial.toString(16).toUpperCase(Locale.ROOT), 5, "tenant5user");
        result = managementService.validateCertificate(current(serial));
        Assert.assertTrue(result.isValid());
        Assert.assertEquals(result.getTenantId(), Integer.valueOf(5));
        Assert.assertEquals(result.getUsername(), "tenant5user");
    }

    @Test(description = "CV-AC-003: a certificate stored in a tenant other than the caller's is valid for that "
            + "tenant, with that tenant's domain")
    public void testOtherTenant() throws Exception {
        // The caller's tenant is the super tenant (-1234), set up by BaseDeviceManagementCertificateTest.
        insertRow("44444444444444444", 5, "tenant5user");
        CertificateValidationResult result =
                managementService.validateCertificate(current(new BigInteger("44444444444444444")));
        Assert.assertTrue(result.isValid());
        Assert.assertEquals(result.getTenantId(), Integer.valueOf(5));
        Assert.assertEquals(result.getTenantDomain(), TENANT5_DOMAIN);
        Assert.assertEquals(result.getUsername(), "tenant5user");
    }

    @Test(description = "CV-AC-004: a serial with no row in any tenant is NOT_REGISTERED")
    public void testNotRegistered() throws Exception {
        insertRow("55555555555555555", -1234, "admin");
        CertificateValidationResult result =
                managementService.validateCertificate(current(new BigInteger("55555555555555556")));
        Assert.assertFalse(result.isValid());
        Assert.assertEquals(result.getReason(), Reason.NOT_REGISTERED);
        Assert.assertNull(result.getTenantId());
        Assert.assertNull(result.getTenantDomain());
        Assert.assertNull(result.getUsername());
    }

    @Test(description = "CV-AC-005: a registered certificate whose notAfter is in the past is EXPIRED")
    public void testExpired() throws Exception {
        insertRow("66666666666666666", -1234, "admin");
        CertificateValidationResult result =
                managementService.validateCertificate(expired(new BigInteger("66666666666666666")));
        Assert.assertFalse(result.isValid());
        Assert.assertEquals(result.getReason(), Reason.EXPIRED);
        Assert.assertNull(result.getTenantId());
        Assert.assertNull(result.getTenantDomain());
        Assert.assertNull(result.getUsername());
    }

    @Test(description = "CV-AC-006: the same serial in two tenants is AMBIGUOUS")
    public void testAmbiguousTenants() throws Exception {
        insertRow("77777777777777777", -1234, "admin");
        insertRow("77777777777777777", 5, "admin");
        CertificateValidationResult result =
                managementService.validateCertificate(current(new BigInteger("77777777777777777")));
        Assert.assertFalse(result.isValid());
        Assert.assertEquals(result.getReason(), Reason.AMBIGUOUS);
    }

    @Test(description = "CV-AC-006: the same serial in one tenant with two usernames is AMBIGUOUS")
    public void testAmbiguousUsers() throws Exception {
        insertRow("88888888888888888", -1234, "admin");
        insertRow("88888888888888888", -1234, "alice");
        CertificateValidationResult result =
                managementService.validateCertificate(current(new BigInteger("88888888888888888")));
        Assert.assertFalse(result.isValid());
        Assert.assertEquals(result.getReason(), Reason.AMBIGUOUS);
    }

    @Test(description = "CV-AC-006: a decimal row and a hex row of one serial in different tenants is AMBIGUOUS")
    public void testAmbiguousDecimalAndHex() throws Exception {
        BigInteger serial = new BigInteger("99999999999999999");
        insertRow(serial.toString(), -1234, "admin");
        insertRow(serial.toString(16), 5, "admin");
        CertificateValidationResult result = managementService.validateCertificate(current(serial));
        Assert.assertFalse(result.isValid());
        Assert.assertEquals(result.getReason(), Reason.AMBIGUOUS);
    }

    @Test(description = "CV-AC-006: two identical rows (same tenant and username) stay valid")
    public void testIdenticalDuplicatesStayValid() throws Exception {
        insertRow("12121212121212121", 5, "tenant5user");
        insertRow("12121212121212121", 5, "tenant5user");
        CertificateValidationResult result =
                managementService.validateCertificate(current(new BigInteger("12121212121212121")));
        Assert.assertTrue(result.isValid());
        Assert.assertEquals(result.getTenantId(), Integer.valueOf(5));
        Assert.assertEquals(result.getUsername(), "tenant5user");
    }

    @Test(description = "CV-FR-005 order: an expired certificate with ambiguous rows is reported AMBIGUOUS")
    public void testAmbiguousCheckedBeforeExpiry() throws Exception {
        insertRow("13131313131313131", -1234, "admin");
        insertRow("13131313131313131", 5, "admin");
        CertificateValidationResult result =
                managementService.validateCertificate(expired(new BigInteger("13131313131313131")));
        Assert.assertEquals(result.getReason(), Reason.AMBIGUOUS);
    }

    @Test(description = "CV-FR-005 order: an expired certificate with no row is reported NOT_REGISTERED")
    public void testNotRegisteredCheckedBeforeExpiry() throws Exception {
        CertificateValidationResult result =
                managementService.validateCertificate(expired(new BigInteger("14141414141414141")));
        Assert.assertEquals(result.getReason(), Reason.NOT_REGISTERED);
    }

    @Test(description = "CV-AC-007 / CV-NFR-001: a deleted certificate is NOT_REGISTERED on the next call, even when "
            + "the certificate cache still holds it")
    public void testDeletedCertificateNotServedFromCache() throws Exception {
        String serial = "15151515151515151";
        insertRow(serial, -1234, "admin");
        Assert.assertTrue(managementService.validateCertificate(current(new BigInteger(serial))).isValid());

        CertificateResponse cached = new CertificateResponse();
        cached.setSerialNumber(serial);
        cached.setTenantId(-1234);
        cached.setUsername("admin");
        CertificateCacheManagerImpl.getInstance().addCertificateBySerial(serial, cached);
        Assert.assertNotNull(CertificateCacheManagerImpl.getInstance().getCertificateBySerial(serial));

        deleteRows(serial);
        CertificateValidationResult result = managementService.validateCertificate(current(new BigInteger(serial)));
        Assert.assertFalse(result.isValid());
        Assert.assertEquals(result.getReason(), Reason.NOT_REGISTERED);
    }

    @Test(description = "CR-01 / CV-FR-007: the super tenant resolves to carbon.super and the lookup is made once")
    public void testSuperTenantDomain() throws Exception {
        insertRow("16161616161616161", -1234, "admin");
        CertificateValidationResult result =
                managementService.validateCertificate(current(new BigInteger("16161616161616161")));
        Assert.assertTrue(result.isValid());
        Assert.assertEquals(result.getTenantDomain(), SUPER_TENANT_DOMAIN);
        Mockito.verify(tenantManager, Mockito.times(1)).getDomain(-1234);
    }

    @Test(description = "CV-AC-011: a tenant manager failure fails the validation")
    public void testTenantDomainLookupThrows() throws Exception {
        insertRow("17171717171717171", 5, "tenant5user");
        Mockito.doThrow(new UserStoreException("user store down")).when(tenantManager).getDomain(5);
        assertValidationFails(new BigInteger("17171717171717171"));
    }

    @Test(description = "CV-AC-011: a null tenant domain fails the validation")
    public void testTenantDomainNull() throws Exception {
        insertRow("18181818181818181", 5, "tenant5user");
        Mockito.doReturn(null).when(tenantManager).getDomain(5);
        assertValidationFails(new BigInteger("18181818181818181"));
    }

    @Test(description = "CV-AC-011: an empty tenant domain fails the validation")
    public void testTenantDomainEmpty() throws Exception {
        insertRow("19191919191919191", 5, "tenant5user");
        Mockito.doReturn("").when(tenantManager).getDomain(5);
        assertValidationFails(new BigInteger("19191919191919191"));
    }

    @Test(description = "CV-FR-007: a missing realm service fails the validation")
    public void testRealmServiceMissing() throws Exception {
        insertRow("20202020202020202", -1234, "admin");
        CertificateManagementDataHolder.getInstance().setRealmService(null);
        assertValidationFails(new BigInteger("20202020202020202"));
    }

    @Test(description = "CV-AC-012: the tenant manager is not called for NOT_REGISTERED, AMBIGUOUS or EXPIRED")
    public void testNoDomainLookupForInvalidResults() throws Exception {
        CertificateValidationResult result =
                managementService.validateCertificate(current(new BigInteger("21212121212121212")));
        Assert.assertEquals(result.getReason(), Reason.NOT_REGISTERED);
        Assert.assertNull(result.getTenantDomain());

        insertRow("22222222222222223", -1234, "admin");
        insertRow("22222222222222223", 5, "admin");
        result = managementService.validateCertificate(current(new BigInteger("22222222222222223")));
        Assert.assertEquals(result.getReason(), Reason.AMBIGUOUS);
        Assert.assertNull(result.getTenantDomain());

        insertRow("23232323232323232", 5, "tenant5user");
        result = managementService.validateCertificate(expired(new BigInteger("23232323232323232")));
        Assert.assertEquals(result.getReason(), Reason.EXPIRED);
        Assert.assertNull(result.getTenantDomain());

        Mockito.verify(tenantManager, Mockito.never()).getDomain(Mockito.anyInt());
    }

    private void assertValidationFails(BigInteger serial) {
        try {
            managementService.validateCertificate(current(serial));
            Assert.fail("Expected a CertificateManagementException when the tenant domain cannot be resolved");
        } catch (CertificateManagementException e) {
            // expected: CV-FR-007 hard error, mapped to 500 by the admin API
        }
    }
}
