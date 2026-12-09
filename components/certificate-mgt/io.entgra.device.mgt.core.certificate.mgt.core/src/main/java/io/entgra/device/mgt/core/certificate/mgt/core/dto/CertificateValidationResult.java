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

package io.entgra.device.mgt.core.certificate.mgt.core.dto;

/**
 * Outcome of validating a presented certificate against the stored certificate entries of all tenants.
 * When the certificate is valid, the tenant id, tenant domain and username of the matching entry are carried;
 * otherwise a reason is carried and the tenant id, tenant domain and username are null.
 */
public class CertificateValidationResult {

    /**
     * Reasons for which a presented certificate is reported as not valid.
     */
    public enum Reason {
        /** No stored certificate entry carries the serial number of the presented certificate. */
        NOT_REGISTERED,
        /** Stored entries with the serial number belong to more than one tenant or username. */
        AMBIGUOUS,
        /** The presented certificate's validity period has ended. */
        EXPIRED
    }

    private final boolean valid;
    private final Reason reason;
    private final Integer tenantId;
    private final String tenantDomain;
    private final String username;

    private CertificateValidationResult(boolean valid, Reason reason, Integer tenantId, String tenantDomain,
                                        String username) {
        this.valid = valid;
        this.reason = reason;
        this.tenantId = tenantId;
        this.tenantDomain = tenantDomain;
        this.username = username;
    }

    public static CertificateValidationResult valid(int tenantId, String tenantDomain, String username) {
        return new CertificateValidationResult(true, null, tenantId, tenantDomain, username);
    }

    public static CertificateValidationResult invalid(Reason reason) {
        if (reason == null) {
            throw new IllegalArgumentException("Reason is required for an invalid result");
        }
        return new CertificateValidationResult(false, reason, null, null, null);
    }

    public boolean isValid() {
        return valid;
    }

    public Reason getReason() {
        return reason;
    }

    public Integer getTenantId() {
        return tenantId;
    }

    public String getTenantDomain() {
        return tenantDomain;
    }

    public String getUsername() {
        return username;
    }
}
