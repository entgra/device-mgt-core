/*
 * Copyright (c) 2018 - 2023, Entgra (Pvt) Ltd. (http://www.entgra.io) All Rights Reserved.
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
package io.entgra.device.mgt.core.application.mgt.core.dao;

import io.entgra.device.mgt.core.application.mgt.common.ApplicationArtifact;
import io.entgra.device.mgt.core.application.mgt.common.ApplicationInstaller;
import io.entgra.device.mgt.core.application.mgt.common.dto.ApplicationDTO;
import io.entgra.device.mgt.core.application.mgt.common.dto.ApplicationReleaseDTO;
import io.entgra.device.mgt.core.application.mgt.common.services.ApplicationStorageManager;
import io.entgra.device.mgt.core.application.mgt.core.BaseTestCase;
import io.entgra.device.mgt.core.application.mgt.core.config.ConfigurationManager;
import io.entgra.device.mgt.core.application.mgt.core.dao.common.ApplicationManagementDAOFactory;
import io.entgra.device.mgt.core.application.mgt.core.dto.ApplicationsDTO;
import io.entgra.device.mgt.core.application.mgt.core.dto.DeviceTypeCreator;
import io.entgra.device.mgt.core.application.mgt.core.exception.AndroidPackageValidationException;
import io.entgra.device.mgt.core.application.mgt.core.exception.ConflictException;
import io.entgra.device.mgt.core.application.mgt.core.impl.ApplicationManagerImpl;
import io.entgra.device.mgt.core.application.mgt.core.util.APIUtil;
import io.entgra.device.mgt.core.application.mgt.core.util.ConnectionManagerUtil;
import io.entgra.device.mgt.core.device.mgt.common.exceptions.TransactionManagementException;
import io.entgra.device.mgt.core.device.mgt.core.dao.DeviceManagementDAOException;
import io.entgra.device.mgt.core.device.mgt.core.dao.DeviceManagementDAOFactory;
import io.entgra.device.mgt.core.device.mgt.core.dao.DeviceTypeDAO;
import junit.framework.Assert;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

public class ApplicationManagementDAOTest extends BaseTestCase {

    private static final Log log = LogFactory.getLog(ApplicationManagementDAOTest.class);

    @BeforeClass
    public void initialize() throws Exception {
        log.info("Initializing ApplicationManagementDAOTest tests");
        ConfigurationManager configurationManager =  ConfigurationManager.getInstance();
//        super.initializeServices();
    }

    @Test
    public void testAddApplication() throws Exception {
        ApplicationDAO applicationDAO = ApplicationManagementDAOFactory.getApplicationDAO();
        ConnectionManagerUtil.beginDBTransaction();
        applicationDAO.createApplication(ApplicationsDTO.getApp1(), -1234);
        ConnectionManagerUtil.commitDBTransaction();
        ConnectionManagerUtil.closeDBConnection();
    }

    @Test
    public void addDeviceType() throws DeviceManagementDAOException {
        try {
            DeviceManagementDAOFactory.beginTransaction();
            DeviceTypeDAO deviceTypeDAO = DeviceManagementDAOFactory.getDeviceTypeDAO();
            deviceTypeDAO.addDeviceType(DeviceTypeCreator.getDeviceType(), -1234, true);
        } catch (DeviceManagementDAOException e) {
            DeviceManagementDAOFactory.rollbackTransaction();
            log.error("Error occurred while adding dummy device type", e);
            Assert.fail();
        } catch (TransactionManagementException e) {
            log.error("Error occurred while initiating a transaction to add dummy device type", e);
            Assert.fail();
        } finally {
            DeviceManagementDAOFactory.closeConnection();
        }
    }

    // 21691-T01: UT-08, UT-09, UT-10 and UT-11 (APP-AC-2169107 through APP-AC-2169110).
    @Test
    public void androidPackageReferenceUsesTenantPublicationHistoryThenHighestReleaseId() throws Exception {
        int tenantId = -1234;
        ApplicationDAO apps = ApplicationManagementDAOFactory.getApplicationDAO();
        ApplicationReleaseDAO releases = ApplicationManagementDAOFactory.getApplicationReleaseDAO();
        ConnectionManagerUtil.beginDBTransaction();
        try {
            ApplicationDTO application = ApplicationsDTO.getApp1();
            int appId = apps.createApplication(application, tenantId);
            Assert.assertNull(releases.getAndroidReleasePackageReference(appId, tenantId));

            int oldest = addRelease(releases, appId, tenantId, "com.example.original");
            int newest = addRelease(releases, appId, tenantId, "com.example.draft");
            Assert.assertEquals(newest, releases.getAndroidReleasePackageReference(appId, tenantId).getId());
            Assert.assertNull(releases.getAndroidReleasePackageReference(appId, tenantId + 1));

            addPublication(oldest, tenantId, 100);
            addPublication(newest, tenantId, 100);
            addPublication(newest, tenantId + 1, 90);
            ApplicationReleaseDTO chosen = releases.getAndroidReleasePackageReference(appId, tenantId);
            Assert.assertEquals(oldest, chosen.getId());
            Assert.assertEquals("com.example.original", chosen.getPackageName());

            int unusable = addRelease(releases, appId, tenantId, "null");
            addPublication(unusable, tenantId, 95);
            Assert.assertEquals("null", releases.getAndroidReleasePackageReference(appId, tenantId).getPackageName());
        } finally {
            ConnectionManagerUtil.rollbackDBTransaction();
            ConnectionManagerUtil.closeDBConnection();
        }
    }

    // 21691-T01: UT-01/02/03/10/11/12/13 (APP-AC-2169101/02/03/09/10/11/12).
    @Test
    public void androidReleasePreparationChecksMetadataAndReferenceBeforeStorage() throws Throwable {
        AtomicReference<String> apkPackage = new AtomicReference<>();
        AtomicReference<ApplicationReleaseDTO> reference = new AtomicReference<>();
        AtomicBoolean duplicate = new AtomicBoolean();
        AtomicInteger uploads = new AtomicInteger();
        ApplicationStorageManager storage = (ApplicationStorageManager) Proxy.newProxyInstance(
                ApplicationStorageManager.class.getClassLoader(), new Class<?>[]{ApplicationStorageManager.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getAppInstallerData":
                            ApplicationInstaller installer = new ApplicationInstaller();
                            installer.setPackageName(apkPackage.get());
                            installer.setVersion("1");
                            return installer;
                        case "getMD5":
                            return "fixture-hash";
                        case "uploadReleaseArtifact":
                            ((java.io.InputStream) args[2]).close();
                            uploads.incrementAndGet();
                            return null;
                        default:
                            throw new AssertionError(method.getName());
                    }
                });
        ApplicationReleaseDAO releaseDAO = (ApplicationReleaseDAO) Proxy.newProxyInstance(
                ApplicationReleaseDAO.class.getClassLoader(), new Class<?>[]{ApplicationReleaseDAO.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getAndroidReleasePackageReference":
                            Assert.assertEquals(15, args[0]);
                            return reference.get();
                        case "verifyReleaseExistenceByHash":
                            return duplicate.get();
                        default:
                            throw new AssertionError(method.getName());
                    }
                });
        Field storageField = APIUtil.class.getDeclaredField("applicationStorageManager");
        storageField.setAccessible(true);
        Object previousStorage = storageField.get(null);
        ApplicationManagerImpl manager = new ApplicationManagerImpl();
        Field releaseField = ApplicationManagerImpl.class.getDeclaredField("applicationReleaseDAO");
        releaseField.setAccessible(true);
        releaseField.set(manager, releaseDAO);
        Method compare = ApplicationManagerImpl.class.getDeclaredMethod("validateAndroidReleasePackage",
                int.class, int.class, String.class);
        compare.setAccessible(true);
        Method prepare = ApplicationManagerImpl.class.getDeclaredMethod("addApplicationReleaseArtifacts",
                String.class, ApplicationReleaseDTO.class, ApplicationArtifact.class, boolean.class, Integer.class);
        prepare.setAccessible(true);

        Path apk = Files.createTempFile("android-package-validation", ".apk");
        ApplicationArtifact artifact = new ApplicationArtifact();
        artifact.setInstallerName("fixture.apk");
        artifact.setInstallerPath(apk.toString());
        try {
            storageField.set(null, storage);
            for (String invalid : new String[]{null, " ", "null"}) {
                apkPackage.set(invalid);
                assertPackageRejected(prepare, manager, artifact, false, null,
                        AndroidPackageValidationException.Reason.APK_PACKAGE_INVALID);
                assertPackageRejected(prepare, manager, artifact, true, null,
                        AndroidPackageValidationException.Reason.APK_PACKAGE_INVALID);
                assertPackageRejected(prepare, manager, artifact, true, 15,
                        AndroidPackageValidationException.Reason.APK_PACKAGE_INVALID);
            }
            apkPackage.set("com.example.original");
            ApplicationReleaseDTO storedRelease = new ApplicationReleaseDTO();
            reference.set(storedRelease);
            for (String invalid : new String[]{null, " ", "null"}) {
                storedRelease.setPackageName(invalid);
                assertPackageRejected(prepare, manager, artifact, true, 15,
                        AndroidPackageValidationException.Reason.REFERENCE_PACKAGE_UNAVAILABLE);
            }
            storedRelease.setPackageName("com.example.other");
            assertPackageRejected(prepare, manager, artifact, true, 15,
                    AndroidPackageValidationException.Reason.PACKAGE_MISMATCH);
            Assert.assertEquals(0, uploads.get());

            // 21691-T04: UT-16 (APP-AC-2169113/14), shared read-only comparison used by the precheck.
            try {
                compare.invoke(manager, 15, 0, apkPackage.get());
                Assert.fail("Expected mismatch during package comparison");
            } catch (InvocationTargetException e) {
                Assert.assertTrue(e.getCause() instanceof AndroidPackageValidationException);
                Assert.assertEquals(((AndroidPackageValidationException) e.getCause()).getReason(),
                        AndroidPackageValidationException.Reason.PACKAGE_MISMATCH);
            }
            storedRelease.setPackageName(apkPackage.get());
            compare.invoke(manager, 15, 0, apkPackage.get());
            reference.set(null);
            compare.invoke(manager, 15, 0, apkPackage.get());
            Assert.assertEquals(0, uploads.get());
            reference.set(storedRelease);

            duplicate.set(true);
            try {
                prepare.invoke(manager, "android", new ApplicationReleaseDTO(), artifact, true, 15);
                Assert.fail("Expected duplicate binary rejection");
            } catch (InvocationTargetException e) {
                Assert.assertTrue(e.getCause() instanceof ConflictException);
            }
            Assert.assertEquals(0, uploads.get());

            duplicate.set(false);
            prepare.invoke(manager, "android", new ApplicationReleaseDTO(), artifact, true, 15);
            Assert.assertEquals(1, uploads.get());

            reference.set(null);
            ApplicationReleaseDTO first = new ApplicationReleaseDTO();
            prepare.invoke(manager, "android", first, artifact, true, 15);
            Assert.assertEquals(apkPackage.get(), first.getPackageName());
            Assert.assertEquals(2, uploads.get());
        } finally {
            storageField.set(null, previousStorage);
            Files.deleteIfExists(apk);
        }
    }

    private void assertPackageRejected(Method prepare, ApplicationManagerImpl manager, ApplicationArtifact artifact,
                                       boolean newRelease, Integer comparisonAppId,
                                       AndroidPackageValidationException.Reason reason) throws Throwable {
        try {
            prepare.invoke(manager, "android", new ApplicationReleaseDTO(), artifact, newRelease, comparisonAppId);
            Assert.fail("Expected Android package rejection: " + reason);
        } catch (InvocationTargetException e) {
            Assert.assertTrue(e.getCause().toString(), e.getCause() instanceof AndroidPackageValidationException);
            Assert.assertEquals(reason, ((AndroidPackageValidationException) e.getCause()).getReason());
        }
    }

    private int addRelease(ApplicationReleaseDAO releases, int appId, int tenantId, String packageName)
            throws Exception {
        ApplicationReleaseDTO release = new ApplicationReleaseDTO();
        release.setUuid(UUID.randomUUID().toString());
        release.setDescription("Android package fixture");
        release.setVersion("1");
        release.setPackageName(packageName);
        release.setInstallerName("fixture.apk");
        release.setIconName("fixture.png");
        release.setAppHashValue(UUID.randomUUID().toString());
        release.setSupportedOsVersions("1-2");
        release.setCurrentState("CREATED");
        return releases.createRelease(release, appId, tenantId).getId();
    }

    private void addPublication(int releaseId, int tenantId, long timestamp) throws Exception {
        String sql = "INSERT INTO AP_APP_LIFECYCLE_STATE "
                + "(CURRENT_STATE, PREVIOUS_STATE, TENANT_ID, UPDATED_BY, UPDATED_AT, AP_APP_RELEASE_ID) "
                + "VALUES ('PUBLISHED', 'APPROVED', ?, 'test', ?, ?)";
        Connection connection = ConnectionManagerUtil.getDBConnection();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, tenantId);
            statement.setLong(2, timestamp);
            statement.setInt(3, releaseId);
            statement.executeUpdate();
        }
    }
}
