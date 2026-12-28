/*
 * Copyright (c) 2026, Entgra (Pvt) Ltd. (http://www.entgra.io) All Rights Reserved.
 *
 * Entgra (Pvt) Ltd. licenses this file to you under the Apache License,
 * Version 2.0 (the "License"); you may not use this file except
 * in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied. See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */

package io.entgra.device.mgt.core.device.mgt.core.metadata.mgt;

import io.entgra.device.mgt.core.device.mgt.common.metadata.mgt.Metadata;
import io.entgra.device.mgt.core.device.mgt.core.DeviceManagementConstants;
import io.entgra.device.mgt.core.device.mgt.core.metadata.mgt.dao.MetadataDAO;
import io.entgra.device.mgt.core.device.mgt.core.metadata.mgt.dao.MetadataManagementDAOFactory;
import org.testng.Assert;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.wso2.carbon.base.MultitenantConstants;
import org.wso2.carbon.context.PrivilegedCarbonContext;

import javax.sql.DataSource;
import java.io.File;
import java.lang.reflect.Field;
import java.sql.Connection;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Checks which tenant {@link MetadataManagementServiceImpl#retrieveMetadata(String)} reads from.
 * Runs without a server or a database: the DAO is a mock and the tests look at the tenant id passed to it.
 */
public class MetadataTenantSelectionTest {

    private static final int SUPER_TENANT_ID = MultitenantConstants.SUPER_TENANT_ID;
    private static final int REGULAR_TENANT_ID = 4;
    private static final String SUSPEND_KEY = DeviceManagementConstants.MetadataKeys.META_KEY_DEVICE_SUSPEND_ENABLED_TENANTS;
    private static final String EVALUATE_KEY = DeviceManagementConstants.MetadataKeys.META_KEY_EVALUATE_TENANTS;
    private static final String OTHER_KEY = "SOME_UNRELATED_KEY";

    /**
     * The carbon context needs a carbon home before it is first used. Other tests in the suite set it too; this
     * keeps the class runnable on its own.
     */
    @BeforeClass
    public void setCarbonHome() {
        if (System.getProperty("carbon.home") == null) {
            System.setProperty("carbon.home", new File("src/test/resources/carbon-home").getAbsolutePath());
        }
    }

    @DataProvider(name = "tenantSelection")
    public Object[][] tenantSelection() {
        return new Object[][]{
                // metaKey, caller tenant id, tenant id the DAO must be asked for
                {SUSPEND_KEY, REGULAR_TENANT_ID, SUPER_TENANT_ID},
                {SUSPEND_KEY, SUPER_TENANT_ID, SUPER_TENANT_ID},
                {EVALUATE_KEY, REGULAR_TENANT_ID, SUPER_TENANT_ID},
                {EVALUATE_KEY, SUPER_TENANT_ID, SUPER_TENANT_ID},
                {OTHER_KEY, REGULAR_TENANT_ID, REGULAR_TENANT_ID},
                {OTHER_KEY, SUPER_TENANT_ID, SUPER_TENANT_ID}
        };
    }

    /**
     * The two super-tenant keys always read the super tenant; every other key reads the caller's tenant.
     */
    @Test(dataProvider = "tenantSelection")
    public void retrieveMetadataUsesExpectedTenant(String metaKey, int callerTenantId, int expectedTenantId)
            throws Exception {
        MetadataDAO dao = mock(MetadataDAO.class);
        runAsTenant(callerTenantId, dao, service -> {
            service.retrieveMetadata(metaKey);
            verify(dao).getMetadata(expectedTenantId, metaKey);
            verify(dao, times(1)).getMetadata(anyInt(), anyString());
        });
    }

    /**
     * The regular tenant and the super tenant hold different values for the suspend allow-list. Both callers must
     * get the super tenant's value, so a local value is never preferred.
     */
    @Test
    public void suspendAllowListReturnsSuperTenantValueForBothCallers() throws Exception {
        MetadataDAO dao = mock(MetadataDAO.class);
        when(dao.getMetadata(SUPER_TENANT_ID, SUSPEND_KEY)).thenReturn(entry(SUSPEND_KEY, "[\"super-list.com\"]"));
        when(dao.getMetadata(REGULAR_TENANT_ID, SUSPEND_KEY)).thenReturn(entry(SUSPEND_KEY, "[\"local-list.com\"]"));
        for (int callerTenantId : new int[]{REGULAR_TENANT_ID, SUPER_TENANT_ID}) {
            runAsTenant(callerTenantId, dao, service -> {
                Metadata result = service.retrieveMetadata(SUSPEND_KEY);
                Assert.assertNotNull(result);
                Assert.assertEquals(result.getMetaValue(), "[\"super-list.com\"]");
            });
        }
        verify(dao, never()).getMetadata(eq(REGULAR_TENANT_ID), any());
    }

    /**
     * When the super tenant has no entry, the caller's own value must not take its place: the result is empty and
     * the caller's tenant is never read.
     */
    @Test
    public void absentSuperTenantEntryIsNotReplacedByLocalValue() throws Exception {
        MetadataDAO dao = mock(MetadataDAO.class);
        when(dao.getMetadata(SUPER_TENANT_ID, SUSPEND_KEY)).thenReturn(null);
        when(dao.getMetadata(REGULAR_TENANT_ID, SUSPEND_KEY)).thenReturn(entry(SUSPEND_KEY, "[\"local-list.com\"]"));
        runAsTenant(REGULAR_TENANT_ID, dao, service -> {
            Assert.assertNull(service.retrieveMetadata(SUSPEND_KEY));
            verify(dao).getMetadata(SUPER_TENANT_ID, SUSPEND_KEY);
            verify(dao, never()).getMetadata(eq(REGULAR_TENANT_ID), any());
        });
    }

    private interface ServiceCheck {
        void run(MetadataManagementServiceImpl service) throws Exception;
    }

    private static Metadata entry(String key, String value) {
        Metadata metadata = new Metadata();
        metadata.setMetaKey(key);
        metadata.setMetaValue(value);
        return metadata;
    }

    /**
     * Builds the service with the given DAO and runs the check with the caller in the given tenant. The static
     * connection state of the DAO factory and the tenant context are restored afterwards.
     */
    private void runAsTenant(int callerTenantId, MetadataDAO dao, ServiceCheck check) throws Exception {
        DataSource source = mock(DataSource.class);
        when(source.getConnection()).thenReturn(mock(Connection.class));
        Field sourceField = MetadataManagementDAOFactory.class.getDeclaredField("dataSource");
        Field engineField = MetadataManagementDAOFactory.class.getDeclaredField("databaseEngine");
        sourceField.setAccessible(true);
        engineField.setAccessible(true);
        Object previousSource = sourceField.get(null);
        Object previousEngine = engineField.get(null);
        try {
            sourceField.set(null, source);
            engineField.set(null, "H2");
            MetadataManagementServiceImpl service = new MetadataManagementServiceImpl();
            Field daoField = MetadataManagementServiceImpl.class.getDeclaredField("metadataDAO");
            daoField.setAccessible(true);
            daoField.set(service, dao);
            PrivilegedCarbonContext.startTenantFlow();
            try {
                PrivilegedCarbonContext.getThreadLocalCarbonContext().setTenantId(callerTenantId);
                check.run(service);
            } finally {
                PrivilegedCarbonContext.endTenantFlow();
            }
        } finally {
            sourceField.set(null, previousSource);
            engineField.set(null, previousEngine);
        }
    }
}
