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

package io.entgra.device.mgt.core.device.mgt.api.jaxrs.service.impl;

import io.entgra.device.mgt.core.device.mgt.api.jaxrs.beans.MetadataList;
import io.entgra.device.mgt.core.device.mgt.api.jaxrs.service.api.MetadataService;
import io.entgra.device.mgt.core.device.mgt.api.jaxrs.service.impl.util.BillingExclusionAccessChecker;
import io.entgra.device.mgt.core.device.mgt.api.jaxrs.service.impl.util.DefaultBillingExclusionAccessChecker;
import io.entgra.device.mgt.core.device.mgt.api.jaxrs.service.impl.util.RequestValidationUtil;
import io.entgra.device.mgt.core.device.mgt.api.jaxrs.util.DeviceMgtAPIUtils;
import io.entgra.device.mgt.core.device.mgt.common.PaginationRequest;
import io.entgra.device.mgt.core.device.mgt.common.PaginationResult;
import io.entgra.device.mgt.core.device.mgt.common.exceptions.MetadataKeyAlreadyExistsException;
import io.entgra.device.mgt.core.device.mgt.common.exceptions.MetadataKeyNotFoundException;
import io.entgra.device.mgt.core.device.mgt.common.exceptions.MetadataManagementException;
import io.entgra.device.mgt.core.device.mgt.common.metadata.mgt.Metadata;
import io.entgra.device.mgt.core.device.mgt.common.metadata.mgt.MetadataManagementService;
import io.entgra.device.mgt.core.device.mgt.core.billing.BillingExclusionList;
import io.entgra.device.mgt.core.device.mgt.core.util.DeviceManagerUtil;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;

import javax.ws.rs.*;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.List;

import javax.ws.rs.Consumes;
import javax.ws.rs.DELETE;
import javax.ws.rs.DefaultValue;
import javax.ws.rs.GET;
import javax.ws.rs.POST;
import javax.ws.rs.PUT;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.Produces;
import javax.ws.rs.QueryParam;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Response;
import java.util.List;

/**
 * This is the service class for metadata management.
 */
@Path("/metadata")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class MetadataServiceImpl implements MetadataService {

    private static final Log log = LogFactory.getLog(MetadataServiceImpl.class);

    private static final String BILLING_EXCLUSION_REFUSED = "The billing exclusion list is available only to " +
            "administrators of the super tenant who can view Usage.";

    private final BillingExclusionAccessChecker billingExclusionAccessChecker;

    public MetadataServiceImpl() {
        this(new DefaultBillingExclusionAccessChecker());
    }

    protected MetadataServiceImpl(BillingExclusionAccessChecker billingExclusionAccessChecker) {
        this.billingExclusionAccessChecker = billingExclusionAccessChecker;
    }

    protected MetadataManagementService getMetadataManagementService() {
        return DeviceMgtAPIUtils.getMetadataManagementService();
    }

    protected void clearBillingCache() {
        DeviceManagerUtil.removeBillingCache();
    }

    private Response billingExclusionRefused() {
        log.warn("A request for the billing exclusion list was refused: the caller is not an administrator of the " +
                "super tenant with the permission to view Usage.");
        return Response.status(Response.Status.FORBIDDEN).entity(BILLING_EXCLUSION_REFUSED).build();
    }

    /**
     * Leaves the billing exclusion list out of a list or search for a super-tenant caller without the permission to
     * use it. Callers of other tenants cannot have such an entry in their own tenant, so their requests are not
     * changed.
     */
    private void hideBillingExclusionIfNotPermitted(PaginationRequest request) {
        if (billingExclusionAccessChecker.isSuperTenantCaller() && !billingExclusionAccessChecker.isPermitted()) {
            BillingExclusionList.hideFrom(request);
        }
    }

    @GET
    @Override
    public Response getAllMetadataEntries(
            @QueryParam("offset") int offset,
            @DefaultValue("5")
            @QueryParam("limit") int limit) {
        RequestValidationUtil.validatePaginationParameters(offset, limit);
        PaginationRequest request = new PaginationRequest(offset, limit);
        hideBillingExclusionIfNotPermitted(request);
        MetadataList metadataList = new MetadataList();
        try {
            MetadataManagementService metadataManagementService = getMetadataManagementService();
            PaginationResult result = metadataManagementService.retrieveAllMetadata(request);
            metadataList.setCount(result.getRecordsTotal());
            metadataList.setMetadataList((List<Metadata>) result.getData());
            return Response.status(Response.Status.OK).entity(metadataList).build();
        } catch (MetadataManagementException e) {
            String msg = "Error occurred while retrieving metadata list for given parameters [offset:" +
                    offset + ", limit:" + limit + " ]";
            log.error(msg, e);
            return Response.status(Response.Status.INTERNAL_SERVER_ERROR).entity(msg).build();
        }
    }

    @GET
    @Override
    @Path("/{metaKey}")
    public Response getMetadataEntry(
            @PathParam("metaKey") String metaKey) {
        Metadata metadata;
        try {
            if (metaKey.contains("-")) {
                metaKey = metaKey.replace('-', '_');
            }
            if (BillingExclusionList.isExclusionKey(metaKey)) {
                metaKey = BillingExclusionList.canonicalKey(metaKey);
                if (!billingExclusionAccessChecker.isPermitted()) {
                    return billingExclusionRefused();
                }
            }
            metadata = getMetadataManagementService().retrieveMetadata(metaKey);
            return Response.status(Response.Status.OK).entity(metadata).build();
        } catch (MetadataManagementException e) {
            String msg = "Error occurred while getting the metadata entry for metaKey:" + metaKey;
            log.error(msg, e);
            return Response.status(Response.Status.INTERNAL_SERVER_ERROR).entity(msg).build();
        }
    }

    @POST
    @Override
    public Response createMetadataEntry(Metadata metadata) {
        // Every spelling of the exclusion key is resolved to the canonical key, and the caller is checked, before the
        // request is validated or reaches the service.
        if (metadata != null && BillingExclusionList.isExclusionKey(metadata.getMetaKey())) {
            metadata.setMetaKey(BillingExclusionList.canonicalKey(metadata.getMetaKey()));
            if (!billingExclusionAccessChecker.isPermitted()) {
                return billingExclusionRefused();
            }
        }
        RequestValidationUtil.validateMetadata(metadata);
        try {
            Metadata createdMetadata = getMetadataManagementService().createMetadata(metadata);
            clearBillingCache();
            return Response.status(Response.Status.CREATED).entity(createdMetadata).build();
        } catch (MetadataKeyAlreadyExistsException e) {
            String msg = "Metadata entry metaKey:" + metadata.getMetaKey() + " is already exist.";
            log.error(msg, e);
            return Response.status(Response.Status.CONFLICT).entity(msg).build();
        } catch (MetadataManagementException e) {
            String msg = "Error occurred while creating the metadata entry for metaKey:" + metadata.getMetaKey();
            log.error(msg, e);
            return Response.status(Response.Status.INTERNAL_SERVER_ERROR).entity(msg).build();
        }
    }

    @PUT
    @Override
    public Response updateMetadataEntry(Metadata metadata) {
        if (metadata != null && BillingExclusionList.isExclusionKey(metadata.getMetaKey())) {
            metadata.setMetaKey(BillingExclusionList.canonicalKey(metadata.getMetaKey()));
            if (!billingExclusionAccessChecker.isPermitted()) {
                return billingExclusionRefused();
            }
        }
        RequestValidationUtil.validateMetadata(metadata);
        try {
            Metadata updatedMetadata = getMetadataManagementService().updateMetadata(metadata);
            clearBillingCache();
            return Response.status(Response.Status.OK).entity(updatedMetadata).build();
        } catch (MetadataManagementException e) {
            String msg = "Error occurred while updating the metadata entry for metaKey:" + metadata.getMetaKey();
            log.error(msg, e);
            return Response.status(Response.Status.INTERNAL_SERVER_ERROR).entity(msg).build();
        }
    }

    @DELETE
    @Override
    @Path("/{metaKey}")
    public Response deleteMetadataEntry(
            @PathParam("metaKey") String metaKey) {
        try {
            if (metaKey.contains("-")) {
                metaKey = metaKey.replace('-', '_');
            }
            if (BillingExclusionList.isExclusionKey(metaKey)) {
                metaKey = BillingExclusionList.canonicalKey(metaKey);
                if (!billingExclusionAccessChecker.isPermitted()) {
                    return billingExclusionRefused();
                }
            }
            getMetadataManagementService().deleteMetadata(metaKey);
            return Response.status(Response.Status.OK).entity("Metadata entry is deleted successfully.").build();
        } catch (MetadataKeyNotFoundException e) {
            String msg = "Metadata entry metaKey:" + metaKey + " is not found.";
            log.error(msg, e);
            return Response.status(Response.Status.NOT_FOUND).entity(msg).build();
        } catch (MetadataManagementException e) {
            String msg = "Error occurred while deleting the metadata entry for metaKey:" + metaKey;
            log.error(msg, e);
            return Response.status(Response.Status.INTERNAL_SERVER_ERROR).entity(msg).build();
        }
    }

    @GET
    @Override
    @Path("/search/{filter}")
    public Response searchMetadata(
            @PathParam("filter")
            String filter,
            @QueryParam("jsonKey")
            String jsonKey,
            @QueryParam("value")
            String value,
            @QueryParam("offset") int offset,
            @DefaultValue("5")
            @QueryParam("limit") int limit) {
        RequestValidationUtil.validatePaginationParameters(offset, limit);
        PaginationRequest request = new PaginationRequest(offset, limit);
        if (filter == null || filter.trim().isEmpty()) {
            String msg = "Filter parameter is required for searching metadata entries.";
            log.error(msg);
            return Response.status(Response.Status.BAD_REQUEST).entity(msg).build();
        }
        if (jsonKey != null && !jsonKey.trim().isEmpty() && value != null && !value.trim().isEmpty()) {
            HashMap<String, String> customProperty = new HashMap<>();
            customProperty.put(jsonKey, value);
            request.setCustomProperty(customProperty);
        }
        request.setFilter(filter);
        hideBillingExclusionIfNotPermitted(request);
        MetadataList metadataList = new MetadataList();
        try {
            MetadataManagementService metadataManagementService = getMetadataManagementService();
            PaginationResult result = metadataManagementService.searchMetadata(request);
            metadataList.setCount(result.getRecordsTotal());
            metadataList.setMetadataList((List<Metadata>) result.getData());
            return Response.status(Response.Status.OK).entity(metadataList).build();
        } catch (MetadataManagementException e) {
            String msg = "Error occurred while retrieving metadata list for given parameters [offset:" +
                    offset + ", limit:" + limit + " ]";
            log.error(msg, e);
            return Response.status(Response.Status.INTERNAL_SERVER_ERROR).entity(msg).build();
        }
    }

    /**
     * Useful to send files as application/octet-stream responses
     */
    private Response sendFileStream(byte[] content) throws IOException {
        try (ByteArrayInputStream binaryDuplicate = new ByteArrayInputStream(content)) {
            Response.ResponseBuilder response = Response
                    .ok(binaryDuplicate, MediaType.APPLICATION_OCTET_STREAM);
            response.status(Response.Status.OK);
            response.header("Content-Length", content.length);
            return response.build();
        } catch (IOException e) {
            String msg = "Error occurred while creating input stream from buffer array. ";
            log.error(msg, e);
            return Response.status(Response.Status.INTERNAL_SERVER_ERROR).entity(msg).build();
        }
    }
}
