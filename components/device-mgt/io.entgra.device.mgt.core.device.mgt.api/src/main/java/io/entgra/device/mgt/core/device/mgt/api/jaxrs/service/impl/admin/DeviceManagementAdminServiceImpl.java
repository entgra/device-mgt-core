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
package io.entgra.device.mgt.core.device.mgt.api.jaxrs.service.impl.admin;

import io.entgra.device.mgt.core.certificate.mgt.core.exception.CertificateManagementException;
import io.entgra.device.mgt.core.device.mgt.api.jaxrs.beans.DeviceList;
import io.entgra.device.mgt.core.device.mgt.api.jaxrs.beans.ErrorResponse;
import io.entgra.device.mgt.core.device.mgt.api.jaxrs.service.api.admin.DeviceManagementAdminService;
import io.entgra.device.mgt.core.device.mgt.api.jaxrs.service.impl.util.BillingExclusionAccessChecker;
import io.entgra.device.mgt.core.device.mgt.api.jaxrs.service.impl.util.DefaultBillingExclusionAccessChecker;
import io.entgra.device.mgt.core.device.mgt.api.jaxrs.service.impl.util.RequestValidationUtil;
import io.entgra.device.mgt.core.device.mgt.api.jaxrs.util.DeviceMgtAPIUtils;
import io.entgra.device.mgt.core.device.mgt.common.*;
import io.entgra.device.mgt.core.device.mgt.common.configuration.mgt.ConfigurationEntry;
import io.entgra.device.mgt.core.device.mgt.common.configuration.mgt.ConfigurationManagementException;
import io.entgra.device.mgt.core.device.mgt.common.configuration.mgt.PlatformConfiguration;
import io.entgra.device.mgt.core.device.mgt.common.configuration.mgt.PlatformConfigurationManagementService;
import io.entgra.device.mgt.core.device.mgt.common.exceptions.BadRequestException;
import io.entgra.device.mgt.core.device.mgt.common.exceptions.*;
import io.entgra.device.mgt.core.device.mgt.core.billing.BillingSerialSearch;
import io.entgra.device.mgt.core.device.mgt.core.service.DeviceManagementProviderService;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.wso2.carbon.base.MultitenantConstants;
import org.wso2.carbon.context.CarbonContext;
import org.wso2.carbon.context.PrivilegedCarbonContext;
import org.wso2.carbon.user.api.UserStoreException;
import org.wso2.carbon.user.core.service.RealmService;

import javax.validation.constraints.Size;
import javax.ws.rs.*;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Response;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Path("/admin/devices")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class DeviceManagementAdminServiceImpl implements DeviceManagementAdminService {

    private static final Log log = LogFactory.getLog(DeviceManagementAdminServiceImpl.class);

    private final BillingExclusionAccessChecker billingExclusionAccessChecker;

    public DeviceManagementAdminServiceImpl() {
        this(new DefaultBillingExclusionAccessChecker());
    }

    protected DeviceManagementAdminServiceImpl(BillingExclusionAccessChecker billingExclusionAccessChecker) {
        this.billingExclusionAccessChecker = billingExclusionAccessChecker;
    }

    @Override
    @GET
    public Response getDevicesByName(@QueryParam("name") @Size(max = 45) String name,
                                     @QueryParam("type") @Size(min = 2, max = 45) String type,
                                     @QueryParam("tenant-domain") String tenantDomain,
                                     @HeaderParam("If-Modified-Since") String ifModifiedSince,
                                     @QueryParam("offset") int offset,
                                     @QueryParam("limit") int limit) {
        RequestValidationUtil.validatePaginationParameters(offset, limit);
        int currentTenantId = CarbonContext.getThreadLocalCarbonContext().getTenantId();
        if (MultitenantConstants.SUPER_TENANT_ID != currentTenantId) {
            return Response.status(Response.Status.UNAUTHORIZED).entity(
                    new ErrorResponse.ErrorResponseBuilder().setMessage(
                            "Current logged in user is not authorized to perform this operation").build()).build();
        }
        try {
            PrivilegedCarbonContext.startTenantFlow();
            PrivilegedCarbonContext.getThreadLocalCarbonContext().setTenantDomain(tenantDomain);
            PrivilegedCarbonContext.getThreadLocalCarbonContext().setTenantId(DeviceMgtAPIUtils.getTenantId(tenantDomain));

            PaginationRequest request = new PaginationRequest(offset, limit);
            request.setDeviceType(type);
            request.setDeviceName(name);
            List<Device> devices = DeviceMgtAPIUtils.getDeviceManagementService().
                    getDevicesByNameAndType(request, false);

            // setting up paginated result
            DeviceList deviceList = new DeviceList();
            deviceList.setList(devices);
            deviceList.setCount(devices.size());

            return Response.status(Response.Status.OK).entity(deviceList).build();
        } catch (DeviceManagementException e) {
            String msg = "Error occurred at server side while fetching device list.";
            log.error(msg, e);
            return Response.serverError().entity(
                    new ErrorResponse.ErrorResponseBuilder().setMessage(msg).build()).build();
        } finally {
            PrivilegedCarbonContext.endTenantFlow();
        }
    }

    @Override
    @Path("/count")
    @GET
    public Response getDeviceCount(@QueryParam("status") String status) {
        int deviceCount;
        try {
            if (status == null) {
                deviceCount = DeviceMgtAPIUtils.getDeviceManagementService().getDeviceCount();
            } else {
                deviceCount = DeviceMgtAPIUtils.getDeviceManagementService().getDeviceCount(EnrolmentInfo.Status.valueOf(status));
            }
        } catch (DeviceManagementException e) {
            String msg = "Error occurred while fetching device count.";
            log.error(msg, e);
            return Response.serverError().entity(
                    new ErrorResponse.ErrorResponseBuilder().setMessage(msg).build()).build();
        }
        return Response.status(Response.Status.OK).entity(deviceCount).build();
    }

    @PUT
    @Override
    @Path("/device-owner")
    public Response updateEnrollOwner(
            @QueryParam("owner") String owner,
            List<String> deviceIdentifiers) {
        try {
            if (DeviceMgtAPIUtils.getDeviceManagementService().updateEnrollment(owner, true, deviceIdentifiers)) {
                String msg = "Device owner is updated successfully.";
                return Response.status(Response.Status.OK).entity(msg).build();
            }
            String msg = "Device owner updating is failed.";
            log.error(msg);
            return Response.status(Response.Status.INTERNAL_SERVER_ERROR).entity(msg).build();
        } catch (InvalidDeviceException e) {
            String msg = "Invalid device identifiers are found with the request.";
            log.error(msg, e);
            return Response.status(Response.Status.BAD_REQUEST).entity(msg).build();
        } catch (DeviceManagementException e) {
            String msg = "Error occurred when updating device owners.";
            log.error(msg, e);
            return Response.status(Response.Status.INTERNAL_SERVER_ERROR).entity(msg).build();
        } catch (UserNotFoundException e) {
            String msg = "Could not found the owner in user store to update the owner of devices.";
            log.error(msg, e);
            return Response.status(Response.Status.BAD_REQUEST).entity(msg).build();
        }
    }

    @PUT
    @Override
    @Path("/permanent-delete")
    public Response deleteDevicesPermanently(List<String> deviceIdentifiers) {
        DeviceManagementProviderService deviceManagementProviderService =
                DeviceMgtAPIUtils.getDeviceManagementService();
        try {
            List<Device> existingDevices =
                    deviceManagementProviderService.getDeviceByIdList(deviceIdentifiers);
            List<String> deletedDeviceIdentifiers = new ArrayList<>();
            for (Device device : existingDevices) {
                if (device != null && device.getEnrolmentInfo() != null
                        && EnrolmentInfo.Status.REMOVED.equals(device.getEnrolmentInfo().getStatus())
                        && device.getDeviceIdentifier() != null) {
                    deletedDeviceIdentifiers.add(device.getDeviceIdentifier());
                }
            }
            if (!deviceManagementProviderService.deleteDevices(deviceIdentifiers)) {
                String msg = "Found un-deployed device type.";
                log.error(msg);
                return Response.status(Response.Status.INTERNAL_SERVER_ERROR).entity(
                        new ErrorResponse.ErrorResponseBuilder().setMessage(msg).build()).build();
            }
            if (!deletedDeviceIdentifiers.isEmpty()) {
                DeviceMgtAPIUtils.getCertificateManagementService()
                        .removeCertificatesForDevices(deletedDeviceIdentifiers);
            }
            return Response.status(Response.Status.OK).entity(true).build();
        } catch (CertificateManagementException e) {
            String msg = "Error encountered while deleting the certificates of the permanently deleted devices";
            log.error(msg, e);
            return Response.status(Response.Status.INTERNAL_SERVER_ERROR).entity(
                    new ErrorResponse.ErrorResponseBuilder().setMessage(msg).build()).build();
        } catch (DeviceManagementException e) {
            String msg = "Error encountered while permanently deleting devices";
            log.error(msg, e);
            return Response.status(Response.Status.INTERNAL_SERVER_ERROR).entity(
                    new ErrorResponse.ErrorResponseBuilder().setMessage(msg).build()).build();
        } catch (InvalidDeviceException e) {
            String msg = "Found Invalid devices";
            log.error(msg, e);
            return Response.status(Response.Status.BAD_REQUEST).entity(msg).build();
        }
    }

    @POST
    @Path("/{deviceId}/{featureCode}")
    @Override
    public Response triggerCorrectiveActions(
            @PathParam("deviceId") String deviceIdentifier,
            @PathParam("featureCode") String featureCode,
            List<String> actions) {
        DeviceManagementProviderService deviceManagementService = DeviceMgtAPIUtils.getDeviceManagementService();
        PlatformConfigurationManagementService platformConfigurationManagementService = DeviceMgtAPIUtils
                .getPlatformConfigurationManagementService();
        try {
            PlatformConfiguration config = platformConfigurationManagementService
                    .getConfiguration(MDMAppConstants.RegistryConstants.GENERAL_CONFIG_RESOURCE_PATH);
            List<ConfigurationEntry> configList = config.getConfiguration();
            deviceManagementService.triggerCorrectiveActions(deviceIdentifier, featureCode, actions, configList);
        } catch (ConfigurationManagementException e) {
            String msg = "Error occurred while processing platform configuration.";
            log.error(msg);
            return Response.status(Response.Status.INTERNAL_SERVER_ERROR).entity(msg).build();
        } catch (BadRequestException e) {
            String msg = "Bad request, cannot proceed. Hence verify the request and re-try";
            log.error(msg);
            return Response.status(Response.Status.BAD_REQUEST).entity(msg).build();
        } catch (DeviceManagementException e) {
            String msg = "Error occurred while getting device data which has ID: " + deviceIdentifier;
            log.error(msg);
            return Response.status(Response.Status.INTERNAL_SERVER_ERROR).entity(msg).build();
        } catch (DeviceNotFoundException e) {
            String msg = "Could not find an device";
            log.error(msg);
            return Response.status(Response.Status.NOT_FOUND).entity(msg).build();
        }
        return Response.status(Response.Status.OK).entity("Triggered action successfully").build();
    }

    @GET
    @Override
    @Path("/billing")
    public Response getBilling(
            @QueryParam("tenantDomain") String tenantDomain,
            @QueryParam("startDate") Timestamp startDate,
            @QueryParam("endDate") Timestamp endDate) {
        try {
            PaginationResult result;
            int tenantId = 0;
            RealmService realmService = DeviceMgtAPIUtils.getRealmService();

            int tenantIdContext = CarbonContext.getThreadLocalCarbonContext().getTenantId();

            if (!tenantDomain.isEmpty()) {
                tenantId = realmService.getTenantManager().getTenantId(tenantDomain);
            }
            if (tenantIdContext != MultitenantConstants.SUPER_TENANT_ID && tenantIdContext != tenantId) {
                String msg = "Current logged in user is not authorized to  access billing details of other tenants";
                log.error(msg);
                return Response.status(Response.Status.UNAUTHORIZED).entity(msg).build();
            } else {
                DeviceList devices = new DeviceList();
                DeviceManagementProviderService dms = DeviceMgtAPIUtils.getDeviceManagementService();
                result = dms.createBillingFile(tenantId, tenantDomain, startDate, endDate);
                devices.setList((List<Device>) result.getData());
                devices.setDeviceCount(result.getTotalDeviceCount());
                devices.setMessage(result.getMessage());
                devices.setTotalCost(result.getTotalCost());
                devices.setBillPeriod(startDate.toString() + " - " + endDate.toString());
                return Response.status(Response.Status.OK).entity(devices).build();
            }
        } catch (BadRequestException e) {
            String msg = "Bad request, can't proceed. Hence verify the request and re-try";
            log.error(msg, e);
            return Response.status(Response.Status.BAD_REQUEST).entity(msg).build();
        } catch (DeviceManagementException e) {
            String msg = "Error occurred while retrieving billing data";
            log.error(msg, e);
            return Response.status(Response.Status.INTERNAL_SERVER_ERROR).entity(msg).build();
        } catch (UserStoreException e) {
            String msg = "Error occurred while processing tenant configuration.";
            log.error(msg, e);
            return Response.status(Response.Status.INTERNAL_SERVER_ERROR).entity(msg).build();
        }
    }

    /**
     * Runs the query of the serial search. It is separate so that a test can replace the database.
     */
    protected List<String> searchBillingSerials(String normalizedPrefix, int limit)
            throws DeviceManagementException {
        return BillingSerialSearch.search(normalizedPrefix, limit);
    }

    @GET
    @Override
    @Path("/billing/serials")
    public Response getBillingSerials(@QueryParam("prefix") String prefix) {
        // The caller is checked before the term, so a refused caller never learns whether a term is accepted.
        if (!billingExclusionAccessChecker.isPermitted()) {
            log.warn("A serial search was refused because the caller is not in the super tenant or cannot view Usage");
            return Response.status(Response.Status.FORBIDDEN).entity("The serial search is available only to " +
                    "administrators of the super tenant who can view Usage.").build();
        }
        String term = prefix == null ? "" : prefix.trim();
        if (term.length() < BillingSerialSearch.MIN_PREFIX_LENGTH) {
            return Response.status(Response.Status.BAD_REQUEST).entity("The search term must have at least " +
                    BillingSerialSearch.MIN_PREFIX_LENGTH + " characters after trimming.").build();
        }
        try {
            List<String> results = searchBillingSerials(term.toUpperCase(Locale.ROOT),
                    BillingSerialSearch.MAX_RESULTS);
            return Response.status(Response.Status.OK).entity(results).build();
        } catch (DeviceManagementException e) {
            // Neither the message nor the log holds the term.
            String msg = "Error occurred while searching the serials of the devices";
            log.error(msg, e);
            return Response.status(Response.Status.INTERNAL_SERVER_ERROR).entity(msg).build();
        }
    }
}
