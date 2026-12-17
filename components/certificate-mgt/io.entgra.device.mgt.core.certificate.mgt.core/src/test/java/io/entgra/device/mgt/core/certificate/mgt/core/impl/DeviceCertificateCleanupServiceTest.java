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

import io.entgra.device.mgt.core.certificate.mgt.core.cache.CertificateCacheManager;
import io.entgra.device.mgt.core.certificate.mgt.core.cache.impl.CertificateCacheManagerImpl;
import io.entgra.device.mgt.core.certificate.mgt.core.dao.CertificateDAO;
import io.entgra.device.mgt.core.certificate.mgt.core.dao.CertificateManagementDAOException;
import io.entgra.device.mgt.core.certificate.mgt.core.dao.CertificateManagementDAOFactory;
import io.entgra.device.mgt.core.certificate.mgt.core.dto.CertificateResponse;
import io.entgra.device.mgt.core.certificate.mgt.core.exception.CertificateManagementException;
import io.entgra.device.mgt.core.certificate.mgt.core.service.CertificateManagementServiceImpl;
import org.mockito.InOrder;
import org.mockito.Mockito;
import org.powermock.api.mockito.PowerMockito;
import org.powermock.core.classloader.annotations.PowerMockIgnore;
import org.powermock.core.classloader.annotations.PrepareForTest;
import org.powermock.modules.testng.PowerMockTestCase;
import org.powermock.reflect.Whitebox;
import org.testng.Assert;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.wso2.carbon.context.PrivilegedCarbonContext;

import javax.cache.Cache;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@PowerMockIgnore({"javax.management.*", "javax.net.ssl.*", "org.apache.log4j.*", "org.mockito.*"})
@org.powermock.core.classloader.annotations.SuppressStaticInitializationFor({
        "org.wso2.carbon.context.CarbonContext", "org.wso2.carbon.context.PrivilegedCarbonContext"})
@PrepareForTest({CertificateManagementDAOFactory.class, CertificateCacheManagerImpl.class,
        PrivilegedCarbonContext.class})
public class DeviceCertificateCleanupServiceTest extends PowerMockTestCase {
    private CertificateDAO dao;
    private Connection connection;
    private CertificateCacheManager cacheManager;
    private CertificateManagementServiceImpl service;

    @BeforeMethod
    public void setup() throws Exception {
        PowerMockito.mockStatic(CertificateManagementDAOFactory.class);
        PowerMockito.mockStatic(CertificateCacheManagerImpl.class);
        PowerMockito.mockStatic(PrivilegedCarbonContext.class);
        PrivilegedCarbonContext context = Mockito.mock(PrivilegedCarbonContext.class);
        Mockito.when(PrivilegedCarbonContext.getThreadLocalCarbonContext()).thenReturn(context);
        Mockito.when(context.getTenantId()).thenReturn(7);
        dao = Mockito.mock(CertificateDAO.class);
        connection = Mockito.mock(Connection.class);
        cacheManager = Mockito.mock(CertificateCacheManager.class);
        Mockito.when(CertificateManagementDAOFactory.getCertificateDAO()).thenReturn(dao);
        Mockito.when(CertificateManagementDAOFactory.getConnection()).thenReturn(connection);
        Mockito.when(CertificateCacheManagerImpl.getInstance()).thenReturn(cacheManager);
        Mockito.when(dao.removeCertificatesForDevice("dev-1", 7)).thenReturn(Arrays.asList("a", "b"));
        service = Whitebox.invokeConstructor(CertificateManagementServiceImpl.class);
    }

    @Test(description = "UT-01/02 DCC-AC-001/002 automatic cleanup has no manual metadata gate")
    public void commitsBeforeEvictingWithoutManualGate() throws Exception {
        service.removeCertificatesForDevices(Collections.singletonList("dev-1"));
        InOrder order = Mockito.inOrder(dao, connection, cacheManager);
        order.verify(dao).removeCertificatesForDevice("dev-1", 7);
        order.verify(connection).commit();
        order.verify(cacheManager).removeCertificates(Arrays.asList("a", "b"), 7);
    }

    @Test(description = "UT-06 DCC-AC-006 cleanup failure propagates and rolls back")
    public void daoFailureDoesNotCommitOrEvict() throws Exception {
        CertificateManagementDAOException cause = new CertificateManagementDAOException("synthetic failure");
        Mockito.when(dao.removeCertificatesForDevice("dev-1", 7)).thenThrow(cause);
        try {
            service.removeCertificatesForDevices(Collections.singletonList("dev-1"));
            Assert.fail("Cleanup failure must propagate");
        } catch (CertificateManagementException e) {
            Assert.assertSame(e.getCause(), cause);
        }
        Mockito.verify(connection).rollback();
        Mockito.verify(connection, Mockito.never()).commit();
        Mockito.verifyZeroInteractions(cacheManager);
    }

    @Test(description = "UT-06 DCC-AC-006 commit failure cannot report cleanup success")
    public void commitFailurePropagates() throws Exception {
        SQLException cause = new SQLException("synthetic commit failure");
        Mockito.doThrow(cause).when(connection).commit();
        try {
            service.removeCertificatesForDevices(Collections.singletonList("dev-1"));
            Assert.fail("Commit failure must propagate");
        } catch (CertificateManagementException e) {
            Assert.assertSame(e.getCause(), cause);
        }
        Mockito.verify(connection).rollback();
        Mockito.verifyZeroInteractions(cacheManager);
    }

    @Test(description = "UT-06/07 DCC-AC-006/007 cache failure cannot report complete success")
    public void cacheFailurePropagates() throws Exception {
        RuntimeException cause = new IllegalStateException("synthetic cache failure");
        Mockito.doThrow(cause).when(cacheManager).removeCertificates(Arrays.asList("a", "b"), 7);
        try {
            service.removeCertificatesForDevices(Collections.singletonList("dev-1"));
            Assert.fail("Cache failure must propagate");
        } catch (CertificateManagementException e) {
            Assert.assertSame(e.getCause(), cause);
        }
        Mockito.verify(connection).commit();
    }

    @Test(description = "UT-07 DCC-AC-007 serial/CN aliases evicted; other tenant and serial retained")
    @SuppressWarnings("unchecked")
    public void evictsOnlyAffectedCacheValues() throws Exception {
        Map<String, CertificateResponse> values = new LinkedHashMap<>();
        CertificateResponse removed = response("a", 7);
        values.put("S_a", removed);
        values.put("C_device", removed);
        values.put("S_other", response("other", 7));
        values.put("C_otherTenant", response("a", 8));
        Cache<String, CertificateResponse> cache = Mockito.mock(Cache.class);
        List<Cache.Entry<String, CertificateResponse>> entries = new ArrayList<>();
        for (Map.Entry<String, CertificateResponse> value : values.entrySet()) {
            Cache.Entry<String, CertificateResponse> entry = Mockito.mock(Cache.Entry.class);
            Mockito.when(entry.getKey()).thenReturn(value.getKey());
            Mockito.when(entry.getValue()).thenReturn(value.getValue());
            entries.add(entry);
        }
        Mockito.when(cache.iterator()).thenAnswer(invocation -> entries.iterator());
        Mockito.when(cache.remove(Mockito.anyString()))
                .thenAnswer(invocation -> values.remove((String) invocation.getArguments()[0]) != null);
        Mockito.when(CertificateCacheManagerImpl.getCertificateCache()).thenReturn(cache);
        CertificateCacheManagerImpl manager = Whitebox.invokeConstructor(CertificateCacheManagerImpl.class);
        manager.removeCertificates(Collections.singletonList("a"), 7);
        Assert.assertFalse(values.containsKey("S_a"));
        Assert.assertFalse(values.containsKey("C_device"));
        Assert.assertTrue(values.containsKey("S_other"));
        Assert.assertTrue(values.containsKey("C_otherTenant"));
    }

    @Test(description = "UT-08 DCC-AC-008 cleanup supports absent/disabled cache")
    public void disabledCacheIsSafe() throws Exception {
        Mockito.when(CertificateCacheManagerImpl.getCertificateCache()).thenReturn(null);
        CertificateCacheManagerImpl manager = Whitebox.invokeConstructor(CertificateCacheManagerImpl.class);
        manager.removeCertificates(Collections.singletonList("a"), 7);
    }

    private CertificateResponse response(String serial, int tenant) {
        CertificateResponse response = new CertificateResponse();
        response.setSerialNumber(serial);
        response.setTenantId(tenant);
        return response;
    }
}
