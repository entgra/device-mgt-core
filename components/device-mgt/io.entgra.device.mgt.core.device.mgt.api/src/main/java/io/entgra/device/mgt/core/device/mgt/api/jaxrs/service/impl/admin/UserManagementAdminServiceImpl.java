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

import io.entgra.device.mgt.core.application.mgt.common.exception.ApplicationManagementException;
import io.entgra.device.mgt.core.device.mgt.common.exceptions.DeviceManagementException;
import io.entgra.device.mgt.core.tenant.mgt.common.exception.TenantMgtException;
import io.entgra.device.mgt.core.tenant.mgt.common.spi.TenantManagerAdminService;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import io.entgra.device.mgt.core.device.mgt.common.DeviceIdentifier;
import io.entgra.device.mgt.core.device.mgt.common.exceptions.PrivacyComplianceException;
import io.entgra.device.mgt.core.device.mgt.api.jaxrs.beans.ErrorResponse;
import io.entgra.device.mgt.core.device.mgt.api.jaxrs.beans.PasswordResetWrapper;
import io.entgra.device.mgt.core.device.mgt.api.jaxrs.beans.RoleScopeBindingUpdateWrapper;
import io.entgra.device.mgt.core.device.mgt.api.jaxrs.service.api.admin.UserManagementAdminService;
import io.entgra.device.mgt.core.device.mgt.api.jaxrs.util.CredentialManagementResponseBuilder;
import io.entgra.device.mgt.core.device.mgt.api.jaxrs.util.DeviceMgtAPIUtils;
import org.wso2.carbon.base.MultitenantConstants;
import org.wso2.carbon.context.CarbonContext;

import javax.validation.constraints.Size;
import javax.ws.rs.Consumes;
import javax.ws.rs.DELETE;
import javax.ws.rs.POST;
import javax.ws.rs.PUT;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.Produces;
import javax.ws.rs.QueryParam;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Response;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

@Path("/admin/users")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class UserManagementAdminServiceImpl implements UserManagementAdminService {

    private static final Log log = LogFactory.getLog(UserManagementAdminServiceImpl.class);
    private static final int SCOPE_BINDING_UPDATE_QUEUE_CAPACITY = 20;

    private final ThreadPoolExecutor scopeBindingUpdateExecutor = new ThreadPoolExecutor(
            1, 1, 0L, TimeUnit.SECONDS, new LinkedBlockingQueue<>(SCOPE_BINDING_UPDATE_QUEUE_CAPACITY),
            task -> new Thread(null, task, "scope-binding-update", 0L, false),
            new ThreadPoolExecutor.AbortPolicy());

    public void shutdownScopeBindingUpdateExecutor() {
        scopeBindingUpdateExecutor.shutdown();
    }

    @POST
    @Path("/credentials")
    @Override
    public Response resetUserPassword(@QueryParam("username")
                                      @Size(max = 45)
                                      String user, @QueryParam("domain") String domain, PasswordResetWrapper credentials) {
        if (domain != null && !domain.isEmpty()) {
            user = domain + '/' + user;
        }
        return CredentialManagementResponseBuilder.buildResetPasswordResponse(user, credentials);
    }

    @DELETE
    @Path("/devices")
    @Override
    public Response deleteDeviceOfUser(@QueryParam("username") String username) {
        try {
            DeviceMgtAPIUtils.getPrivacyComplianceProvider().deleteDevicesOfUser(username);
            return Response.status(Response.Status.OK).build();
        } catch (PrivacyComplianceException e) {
            String msg = "Error occurred while deleting the devices belongs to the user.";
            log.error(msg, e);
            return Response.status(Response.Status.INTERNAL_SERVER_ERROR).entity(msg).build();
        }
    }

    @DELETE
    @Path("/type/{device-type}/id/{device-id}")
    @Override
    public Response deleteDevice(@PathParam("device-type") @Size(max = 45) String deviceType,
                                 @PathParam("device-id") @Size(max = 45) String deviceId) {

        try {
            DeviceIdentifier deviceIdentifier = new DeviceIdentifier(deviceId, deviceType);
            DeviceMgtAPIUtils.getPrivacyComplianceProvider().deleteDeviceDetails(deviceIdentifier);
            return Response.status(Response.Status.OK).build();
        } catch (PrivacyComplianceException e) {
            String msg = "Error occurred while deleting the devices information.";
            log.error(msg, e);
            return Response.status(Response.Status.INTERNAL_SERVER_ERROR).entity(msg).build();
        }
    }

    @DELETE
    @Path("/domain/{tenantDomain}")
    @Override
    public Response deleteTenantByDomain(@PathParam("tenantDomain") String tenantDomain,
                                         @QueryParam("deleteAppArtifacts") boolean deleteAppArtifacts) {
        try {
            if (CarbonContext.getThreadLocalCarbonContext().getTenantId() != MultitenantConstants.SUPER_TENANT_ID){
                String msg = "Only super tenants are allowed to delete tenants.";
                log.error(msg);
                return Response.status(Response.Status.UNAUTHORIZED).entity(msg).build();
            }
            if (MultitenantConstants.SUPER_TENANT_DOMAIN_NAME.equals(tenantDomain)) {
                String msg = "You are not allowed to delete the super tenant.";
                log.error(msg);
                return Response.status(Response.Status.UNAUTHORIZED).entity(msg).build();
            }

            if (log.isDebugEnabled()) {
                log.debug("Tenant Deletion process has been initiated for tenant:" + tenantDomain);
            }

            TenantManagerAdminService tenantManagerAdminService = DeviceMgtAPIUtils.getTenantManagerAdminService();
            int tenantId = tenantManagerAdminService.getTenantId(tenantDomain);

            if (deleteAppArtifacts) {
                DeviceMgtAPIUtils.getApplicationManager().deleteApplicationArtifactsByTenantId(tenantId);
            }
            DeviceMgtAPIUtils.getApplicationManager().deleteApplicationDataByTenantId(tenantId);
            DeviceMgtAPIUtils.getDeviceManagementService().deleteDeviceDataByTenantId(tenantId);
            DeviceMgtAPIUtils.getTenantManagerAdminService().deleteTenant(tenantDomain);

            return Response.status(Response.Status.OK).entity("Tenant Deletion process has been completed " +
                    "successfully for tenant: " + tenantDomain).build();
        } catch (TenantMgtException e) {
            String msg = "Error occurred while deleting tenant: " + tenantDomain;
            log.error(msg, e);
            return Response.status(Response.Status.INTERNAL_SERVER_ERROR).entity(msg).build();
        } catch (ApplicationManagementException e) {
            String msg = "Error occurred while deleting application data of tenant: " + tenantDomain;
            log.error(msg, e);
            return Response.status(Response.Status.INTERNAL_SERVER_ERROR).entity(msg).build();
        } catch (DeviceManagementException e) {
            String msg = "Error occurred while deleting device data of tenant: " + tenantDomain;
            log.error(msg, e);
            return Response.status(Response.Status.INTERNAL_SERVER_ERROR).entity(msg).build();
        }
    }

    @POST
    @Path("/domain/{tenantDomain}/scopes")
    @Override
    public Response publishScopesToTenant(@PathParam("tenantDomain") String tenantDomain) {
        try {
            if (CarbonContext.getThreadLocalCarbonContext().getTenantId() != MultitenantConstants.SUPER_TENANT_ID){
                String msg = "Only super tenants are allowed to publish scopes to tenants.";
                log.error(msg);
                return Response.status(Response.Status.UNAUTHORIZED).entity(msg).build();
            }
            if (MultitenantConstants.SUPER_TENANT_DOMAIN_NAME.equals(tenantDomain)) {
                String msg = "You are not allowed to publish scopes to the super tenant.";
                log.error(msg);
                return Response.status(Response.Status.UNAUTHORIZED).entity(msg).build();
            }

            if (log.isDebugEnabled()) {
                log.debug("Scope publishing process has been initiated for tenant:" + tenantDomain);
            }

            TenantManagerAdminService tenantManagerAdminService = DeviceMgtAPIUtils.getTenantManagerAdminService();
            tenantManagerAdminService.publishScopesToTenant(tenantDomain);

            return Response.status(Response.Status.OK).entity("Scope publishing process has been completed " +
                    "successfully for tenant: " + tenantDomain).build();
        } catch (TenantMgtException e) {
            String msg = "Error occurred while publishing scopes to tenant: " + tenantDomain;
            log.error(msg, e);
            return Response.status(Response.Status.INTERNAL_SERVER_ERROR).entity(msg).build();
        }
    }

    @PUT
    @Path("/domain/{tenantDomain}/scopes/{roleName}")
    @Override
    public Response updateTenantScopeBindings(@PathParam("tenantDomain") String tenantDomain,
                                              @PathParam("roleName") String roleName,
                                              RoleScopeBindingUpdateWrapper scopeBindings) {
        if (MultitenantConstants.SUPER_TENANT_DOMAIN_NAME.equals(tenantDomain)) {
            String msg = "You are not allowed to update scope bindings for the super tenant.";
            log.error(msg);
            return Response.status(Response.Status.UNAUTHORIZED).entity(msg).build();
        }

        if (scopeBindings == null) {
            String msg = "A request body containing the scopes to add and/or remove is required.";
            log.error(msg);
            return Response.status(Response.Status.BAD_REQUEST).entity(msg).build();
        }

        List<String> addedScopes = scopeBindings.getAddedScopes();
        List<String> removedScopes = scopeBindings.getRemovedScopes();
        if ((addedScopes == null || addedScopes.isEmpty())
                && (removedScopes == null || removedScopes.isEmpty())) {
            String msg = "At least one of 'addedScopes' or 'removedScopes' must be provided.";
            log.error(msg);
            return Response.status(Response.Status.BAD_REQUEST).entity(msg).build();
        }

        try {
            scopeBindingUpdateExecutor.execute(() -> {
                try {
                    TenantManagerAdminService tenantManagerAdminService = DeviceMgtAPIUtils.getTenantManagerAdminService();
                    tenantManagerAdminService.updateTenantScopeBindings(tenantDomain, roleName, addedScopes, removedScopes);
                    if (log.isDebugEnabled()) {
                        log.debug("Scope bindings update process completed for tenant: " + tenantDomain
                                + " and role: " + roleName);
                    }
                } catch (TenantMgtException | RuntimeException e) {
                    log.error("Error occurred while updating scope bindings for tenant: " + tenantDomain
                            + " and role: " + roleName, e);
                }
            });
        } catch (RejectedExecutionException e) {
            Response.Status status = Response.Status.SERVICE_UNAVAILABLE;
            ErrorResponse error = new ErrorResponse.ErrorResponseBuilder()
                    .setCode(status.getStatusCode())
                    .setMessage("The scope binding update service cannot accept more requests right now. " +
                            "Please try again shortly.")
                    .build();
            return Response.status(status).type(MediaType.APPLICATION_JSON_TYPE).entity(error).build();
        }

        return Response.status(Response.Status.ACCEPTED).entity("Scope bindings update request has been accepted " +
                "for asynchronous processing for tenant: " + tenantDomain).build();
    }
}
