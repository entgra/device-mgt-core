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

package io.entgra.device.mgt.core.certificate.mgt.cert.admin.api.beans;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;

/**
 * Result of a certificate validation request. The tenant id, tenant domain and username are present only when the
 * certificate is valid, and the reason is present only when it is not. Null fields are left out of the JSON body,
 * for example {"valid":true,"tenantId":-1234,"tenantDomain":"carbon.super","username":"admin"}.
 */
@ApiModel(value = "CertificateValidationResponse", description = "Result of validating a certificate")
public class CertificateValidationResponse {

    @ApiModelProperty(name = "valid", value = "Whether the certificate is valid", required = true)
    private boolean valid;

    @ApiModelProperty(name = "reason", value = "Why the certificate is not valid: NOT_REGISTERED, AMBIGUOUS or "
            + "EXPIRED. Present only when the certificate is not valid")
    private String reason;

    @ApiModelProperty(name = "tenantId", value = "Tenant id of the certificate owner. Present only when the "
            + "certificate is valid")
    private Integer tenantId;

    @ApiModelProperty(name = "tenantDomain", value = "Tenant domain of the certificate owner, for example "
            + "carbon.super. Present only when the certificate is valid", example = "carbon.super")
    private String tenantDomain;

    @ApiModelProperty(name = "username", value = "Username of the certificate owner. Present only when the "
            + "certificate is valid")
    private String username;

    public boolean isValid() {
        return valid;
    }

    public void setValid(boolean valid) {
        this.valid = valid;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public Integer getTenantId() {
        return tenantId;
    }

    public void setTenantId(Integer tenantId) {
        this.tenantId = tenantId;
    }

    public String getTenantDomain() {
        return tenantDomain;
    }

    public void setTenantDomain(String tenantDomain) {
        this.tenantDomain = tenantDomain;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }
}
