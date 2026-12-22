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

package io.entgra.device.mgt.core.device.mgt.core.cache;

import java.sql.Timestamp;
import java.util.Objects;

/**
 * Key of a cached billing result. The key is made of the tenant, the start and end of the billing range and the
 * digest of the billing exclusion list that the result was calculated with, so that a result is only served for
 * the same list. The key is immutable.
 */
public class BillingCacheKey {

    private final String tenantDomain;
    private final Timestamp startDate;
    private final Timestamp endDate;
    private final String exclusionDigest;
    private final int hashCode;

    /**
     * @param tenantDomain    owning tenant of the billing.
     * @param startDate       start date of the billing period.
     * @param endDate         end date of the billing period.
     * @param exclusionDigest digest of the effective billing exclusion list, see
     *                        {@link io.entgra.device.mgt.core.device.mgt.core.billing.BillingExclusionList#digest}.
     */
    public BillingCacheKey(String tenantDomain, Timestamp startDate, Timestamp endDate, String exclusionDigest) {
        this.tenantDomain = tenantDomain;
        this.startDate = startDate;
        this.endDate = endDate;
        this.exclusionDigest = exclusionDigest;
        this.hashCode = Objects.hash(tenantDomain, startDate, endDate, exclusionDigest);
    }

    public String getTenantDomain() {
        return tenantDomain;
    }

    public Timestamp getStartDate() {
        return startDate;
    }

    public Timestamp getEndDate() {
        return endDate;
    }

    public String getExclusionDigest() {
        return exclusionDigest;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (obj == null || !BillingCacheKey.class.isAssignableFrom(obj.getClass())) {
            return false;
        }
        final BillingCacheKey other = (BillingCacheKey) obj;
        return Objects.equals(tenantDomain, other.tenantDomain)
                && Objects.equals(startDate, other.startDate)
                && Objects.equals(endDate, other.endDate)
                && Objects.equals(exclusionDigest, other.exclusionDigest);
    }

    @Override
    public int hashCode() {
        return hashCode;
    }
}
