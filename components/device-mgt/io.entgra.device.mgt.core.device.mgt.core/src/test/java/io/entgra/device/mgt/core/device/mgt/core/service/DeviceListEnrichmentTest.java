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

package io.entgra.device.mgt.core.device.mgt.core.service;

import io.entgra.device.mgt.core.device.mgt.common.Device;
import io.entgra.device.mgt.core.device.mgt.common.DeviceIdentifier;
import io.entgra.device.mgt.core.device.mgt.common.DeviceManager;
import io.entgra.device.mgt.core.device.mgt.common.Feature;
import io.entgra.device.mgt.core.device.mgt.common.PaginationRequest;
import io.entgra.device.mgt.core.device.mgt.common.PaginationResult;
import io.entgra.device.mgt.core.device.mgt.common.app.mgt.Application;
import io.entgra.device.mgt.core.device.mgt.common.device.details.DeviceInfo;
import io.entgra.device.mgt.core.device.mgt.core.dao.DeviceDAO;
import io.entgra.device.mgt.core.device.mgt.core.dao.DeviceManagementDAOFactory;
import io.entgra.device.mgt.core.device.mgt.core.DeviceManagementPluginRepository;
import io.entgra.device.mgt.core.device.mgt.core.dao.ApplicationDAO;
import io.entgra.device.mgt.core.device.mgt.common.spi.DeviceManagementService;
import io.entgra.device.mgt.core.device.mgt.core.device.details.mgt.DeviceInformationManager;
import io.entgra.device.mgt.core.device.mgt.core.internal.DeviceManagementDataHolder;
import org.wso2.carbon.context.CarbonContext;
import org.testng.annotations.AfterMethod;
import org.mockito.Mockito;
import org.powermock.api.mockito.PowerMockito;
import org.powermock.core.classloader.annotations.PowerMockIgnore;
import org.powermock.core.classloader.annotations.PrepareForTest;
import org.powermock.modules.testng.PowerMockTestCase;
import org.powermock.reflect.Whitebox;
import org.testng.Assert;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@PowerMockIgnore({"javax.management.*", "javax.net.ssl.*", "org.apache.log4j.*", "org.mockito.*"})
@org.powermock.core.classloader.annotations.SuppressStaticInitializationFor("org.wso2.carbon.context.CarbonContext")
@PrepareForTest({DeviceManagementDAOFactory.class, CarbonContext.class})
public class DeviceListEnrichmentTest extends PowerMockTestCase {
    private DeviceInformationManager previousInformationManager;

    @AfterMethod(alwaysRun = true)
    public void restoreInformationManager() {
        DeviceManagementDataHolder.getInstance().setDeviceInformationManager(previousInformationManager);
    }

    private DeviceManagementProviderServiceImpl fixture(Device device, DeviceInfo details,
            List<Application> applications, DeviceManager manager) throws Exception {
        PowerMockito.mockStatic(DeviceManagementDAOFactory.class);
        PowerMockito.mockStatic(CarbonContext.class);
        CarbonContext context = Mockito.mock(CarbonContext.class);
        Mockito.when(CarbonContext.getThreadLocalCarbonContext()).thenReturn(context);
        Mockito.when(context.getTenantId()).thenReturn(7);
        DeviceManagementProviderServiceImpl service = Mockito.mock(
                DeviceManagementProviderServiceImpl.class, Mockito.CALLS_REAL_METHODS);
        DeviceInformationManager informationManager = Mockito.mock(DeviceInformationManager.class);
        previousInformationManager = DeviceManagementDataHolder.getInstance().getDeviceInformationManager();
        DeviceManagementDataHolder.getInstance().setDeviceInformationManager(informationManager);
        Mockito.when(informationManager.getDeviceInfo(device)).thenReturn(details);
        ApplicationDAO applicationDAO = Mockito.mock(ApplicationDAO.class);
        Whitebox.setInternalState(service, "applicationDAO", applicationDAO);
        Mockito.when(applicationDAO.getInstalledApplications(Mockito.anyInt(), Mockito.anyInt(), Mockito.eq(7)))
                .thenReturn(applications);
        device.setEnrolmentInfo(new io.entgra.device.mgt.core.device.mgt.common.EnrolmentInfo());
        DeviceManagementPluginRepository repository = Mockito.mock(DeviceManagementPluginRepository.class);
        Whitebox.setInternalState(service, "pluginRepository", repository);
        DeviceManagementService plugin = Mockito.mock(DeviceManagementService.class);
        Mockito.when(repository.getDeviceManagementService("test", 7)).thenReturn(plugin);
        Mockito.when(plugin.getDeviceManager()).thenReturn(manager);
        return service;
    }

    @DataProvider(name = "catalogues")
    public Object[][] catalogues() {
        List<Object[]> cases = new ArrayList<>();
        for (String endpoint : new String[]{"all", "user", "excludeGroup", "excludeTag"}) {
            for (boolean info : new boolean[]{true, false}) {
                for (Boolean apps : new Boolean[]{null, true, false}) {
                    for (Boolean features : new Boolean[]{null, true, false}) {
                        cases.add(new Object[]{endpoint, info, apps, features});
                    }
                }
            }
        }
        return cases.toArray(new Object[0][]);
    }

    // 19763-T02 / UT-01, UT-02, UT-03, UT-06; ADLP-AC-001,002,003,006,007.
    @Test(dataProvider = "catalogues")
    public void listEnrichment(String endpoint, boolean info, Boolean apps, Boolean features) throws Exception {
        Device device = new Device();
        device.setType("test");
        device.setDeviceIdentifier("device-1");
        DeviceInfo details = new DeviceInfo();
        List<Application> applications = Collections.singletonList(new Application());
        DeviceManager manager = Mockito.mock(DeviceManager.class);
        Device pluginDevice = Mockito.mock(Device.class);
        List<Feature> featureList = Collections.singletonList(new Feature());
        List<Device.Property> properties = Collections.singletonList(new Device.Property());
        Mockito.when(manager.getDevice(Mockito.any(DeviceIdentifier.class))).thenReturn(pluginDevice);
        Mockito.when(pluginDevice.getFeatures()).thenReturn(featureList);
        Mockito.when(pluginDevice.getProperties()).thenReturn(properties);
        DeviceManagementProviderServiceImpl service = fixture(device, details, applications, manager);
        DeviceDAO dao = Mockito.mock(DeviceDAO.class);
        Whitebox.setInternalState(service, "deviceDAO", dao);
        PaginationRequest request = new PaginationRequest(0, 10);
        request.setOwner("operator");
        request.setGroupId("excludeGroup".equals(endpoint) ? 1 : 0);
        request.setTagId(1);
        // Reflection makes the pre-implementation failure name the missing flag contract.
        if (apps != null) {
            PaginationRequest.class.getMethod("setRequireApplications", boolean.class).invoke(request, apps);
        }
        if (features != null) {
            PaginationRequest.class.getMethod("setRequireFeatures", boolean.class).invoke(request, features);
        }
        List<Device> rows = Collections.singletonList(device);
        Mockito.when(dao.getDevices(request, 7)).thenReturn(rows);
        Mockito.when(dao.getDevicesOfUser(request, 7)).thenReturn(rows);
        Mockito.when(dao.searchDevicesNotInGroup(request, 7)).thenReturn(rows);
        Mockito.when(dao.searchDevicesNotInTag(request, 7)).thenReturn(rows);
        PaginationResult result;
        switch (endpoint) {
            case "user": result = service.getDevicesOfUser(request, info); break;
            case "excludeGroup": result = service.getDevicesNotInGroup(request, info); break;
            case "excludeTag": result = service.getDevicesNotInTag(request, info); break;
            default: result = service.getAllDevices(request, info);
        }
        Assert.assertSame(result.getData().get(0), device);
        Assert.assertSame(device.getDeviceInfo(), info ? details : null);
        Assert.assertSame(device.getProperties(), info ? properties : null);
        Assert.assertSame(device.getApplications(), info && !Boolean.FALSE.equals(apps) ? applications : null);
        Assert.assertSame(device.getFeatures(), info && !Boolean.FALSE.equals(features) ? featureList : null);
        ApplicationDAO applicationDAO = Whitebox.getInternalState(service, "applicationDAO");
        Mockito.verify(applicationDAO, Mockito.times(info && !Boolean.FALSE.equals(apps) ? 1 : 0))
                .getInstalledApplications(Mockito.anyInt(), Mockito.anyInt(), Mockito.eq(7));
        Mockito.verify(pluginDevice, Mockito.times(info && !Boolean.FALSE.equals(features) ? 1 : 0)).getFeatures();
        Mockito.verify(DeviceManagementDataHolder.getInstance().getDeviceInformationManager(),
                Mockito.times(info ? 1 : 0)).getDeviceInfo(device);
    }

    // 19763-T02 / UT-05 / ADLP-AC-005: single-device enrichment remains independent.
    @Test
    public void singleDeviceRetainsCatalogues() throws Exception {
        Device device = new Device();
        device.setType("test");
        DeviceInfo details = new DeviceInfo();
        List<Application> apps = Collections.singletonList(new Application());
        DeviceManager manager = Mockito.mock(DeviceManager.class);
        Device plugin = new Device();
        List<Feature> features = Collections.singletonList(new Feature());
        plugin.setFeatures(features);
        Mockito.when(manager.getDevice(Mockito.any(DeviceIdentifier.class))).thenReturn(plugin);
        DeviceManagementProviderServiceImpl service = fixture(device, details, apps, manager);
        Whitebox.invokeMethod(service, "populateAllDeviceInfo", device);
        Assert.assertSame(device.getDeviceInfo(), details);
        Assert.assertSame(device.getApplications(), apps);
        Assert.assertSame(device.getFeatures(), features);
    }
}
