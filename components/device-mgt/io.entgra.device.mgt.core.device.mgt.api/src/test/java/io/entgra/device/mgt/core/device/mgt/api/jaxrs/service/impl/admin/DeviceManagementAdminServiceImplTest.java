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

package io.entgra.device.mgt.core.device.mgt.api.jaxrs.service.impl.admin;

import io.entgra.device.mgt.core.certificate.mgt.core.service.CertificateManagementService;
import io.entgra.device.mgt.core.device.mgt.api.jaxrs.util.DeviceMgtAPIUtils;
import io.entgra.device.mgt.core.device.mgt.common.Device;
import io.entgra.device.mgt.core.device.mgt.common.EnrolmentInfo;
import io.entgra.device.mgt.core.device.mgt.core.service.DeviceManagementProviderService;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.powermock.api.mockito.PowerMockito;
import org.powermock.core.classloader.annotations.PowerMockIgnore;
import org.powermock.core.classloader.annotations.PrepareForTest;
import org.powermock.core.classloader.annotations.SuppressStaticInitializationFor;
import org.testng.Assert;
import org.testng.IObjectFactory;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.ObjectFactory;
import org.testng.annotations.Test;

import javax.ws.rs.core.Response;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Permanent-delete must only clean certificates for IDs this request actually deletes.
 */
@PowerMockIgnore({"javax.ws.rs.*", "org.apache.log4j.*", "javax.xml.parsers", "org.mockito.*"})
@SuppressStaticInitializationFor({"io.entgra.device.mgt.core.device.mgt.api.jaxrs.util.DeviceMgtAPIUtils",
        "org.wso2.carbon.context.CarbonContext", "org.wso2.carbon.context.PrivilegedCarbonContext"})
@PrepareForTest({DeviceMgtAPIUtils.class})
public class DeviceManagementAdminServiceImplTest {

    private DeviceManagementAdminServiceImpl adminService;
    private DeviceManagementProviderService deviceManagementProviderService;
    private CertificateManagementService certificateManagementService;

    @ObjectFactory
    public IObjectFactory getObjectFactory() {
        return new org.powermock.modules.testng.PowerMockObjectFactory();
    }

    @BeforeMethod
    public void init() {
        adminService = new DeviceManagementAdminServiceImpl();
        deviceManagementProviderService = Mockito.mock(DeviceManagementProviderService.class);
        certificateManagementService = Mockito.mock(CertificateManagementService.class);
        PowerMockito.stub(PowerMockito.method(DeviceMgtAPIUtils.class, "getDeviceManagementService"))
                .toReturn(deviceManagementProviderService);
        PowerMockito.stub(PowerMockito.method(DeviceMgtAPIUtils.class, "getCertificateManagementService"))
                .toReturn(certificateManagementService);
    }

    @Test(description = "Mixed batch with a stale ID only cleans certificates for deleted devices")
    public void permanentDeleteMixedBatchCleansCertificatesForDeletedIdsOnly() throws Exception {
        String deletedId = "removed-device";
        String staleId = "stale-device";
        List<String> requestIds = Arrays.asList(deletedId, staleId);

        Device removed = new Device();
        removed.setDeviceIdentifier(deletedId);
        removed.setEnrolmentInfo(new EnrolmentInfo("admin", EnrolmentInfo.OwnerShip.BYOD,
                EnrolmentInfo.Status.REMOVED));

        Mockito.when(deviceManagementProviderService.getDeviceByIdList(requestIds))
                .thenReturn(Collections.singletonList(removed));
        Mockito.when(deviceManagementProviderService.deleteDevices(requestIds)).thenReturn(true);

        Response response = adminService.deleteDevicesPermanently(requestIds);
        Assert.assertEquals(response.getStatus(), Response.Status.OK.getStatusCode());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<String>> certIdsCaptor = ArgumentCaptor.forClass((Class) List.class);
        Mockito.verify(certificateManagementService).removeCertificatesForDevices(certIdsCaptor.capture());
        Assert.assertEquals(certIdsCaptor.getValue(), Collections.singletonList(deletedId));
        Assert.assertFalse(certIdsCaptor.getValue().contains(staleId));
    }
}
