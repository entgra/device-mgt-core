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

import io.entgra.device.mgt.core.device.mgt.common.PaginationResult;
import io.entgra.device.mgt.core.device.mgt.common.exceptions.DeviceManagementException;
import io.entgra.device.mgt.core.device.mgt.core.billing.BillingExclusionList;

import java.sql.Timestamp;
import java.util.List;

public interface BillingCacheManager {
    /**
     * Adds a given billing object to the billing-cache for the empty billing exclusion list.
     * @param startDate - startDate of the billing period.
     * @param endDate - endDate of the billing period.
     * @param paginationResult - PaginationResult object to be added.
     * @param tenantDomain - Owning tenant of the billing.
     *
     */
    default void addBillingToCache(PaginationResult paginationResult, String tenantDomain, Timestamp startDate, Timestamp endDate) throws DeviceManagementException {
        addBillingToCache(paginationResult, tenantDomain, startDate, endDate, BillingExclusionList.EMPTY_DIGEST);
    }

    /**
     * Adds a given billing object to the billing-cache.
     * @param startDate - startDate of the billing period.
     * @param endDate - endDate of the billing period.
     * @param paginationResult - PaginationResult object to be added.
     * @param tenantDomain - Owning tenant of the billing.
     * @param exclusionDigest - digest of the billing exclusion list the billing was calculated with.
     *
     */
    void addBillingToCache(PaginationResult paginationResult, String tenantDomain, Timestamp startDate, Timestamp endDate, String exclusionDigest) throws DeviceManagementException;

    /**
     * Removes a billing object, calculated with the empty billing exclusion list, from billing-cache.
     * @param startDate - startDate of the billing period.
     * @param endDate - endDate of the billing period.
     * @param tenantDomain - Owning tenant of the billing.
     *
     */
    default void removeBillingFromCache(String tenantDomain, Timestamp startDate, Timestamp endDate) throws DeviceManagementException {
        removeBillingFromCache(tenantDomain, startDate, endDate, BillingExclusionList.EMPTY_DIGEST);
    }

    /**
     * Removes a billing object from billing-cache.
     * @param startDate - startDate of the billing period.
     * @param endDate - endDate of the billing period.
     * @param tenantDomain - Owning tenant of the billing.
     * @param exclusionDigest - digest of the billing exclusion list the billing was calculated with.
     *
     */
    void removeBillingFromCache(String tenantDomain, Timestamp startDate, Timestamp endDate, String exclusionDigest) throws DeviceManagementException;

    /**
     * Removes a list of devices from billing-cache.
     * @param billingList - List of Cache-Keys of the billing objects to be removed.
     *
     */
    void removeBillingsFromCache(List<BillingCacheKey> billingList) throws DeviceManagementException;

    /**
     * Updates a given billing object, calculated with the empty billing exclusion list, in the billing-cache.
     * @param startDate - startDate of the billing period.
     * @param endDate - endDate of the billing period.
     * @param paginationResult - PaginationResult object to be updated.
     * @param tenantDomain - Owning tenant of the billing.
     *
     */
    default void updateBillingInCache(PaginationResult paginationResult, String tenantDomain, Timestamp startDate, Timestamp endDate) throws DeviceManagementException {
        updateBillingInCache(paginationResult, tenantDomain, startDate, endDate, BillingExclusionList.EMPTY_DIGEST);
    }

    /**
     * Updates a given billing object in the billing-cache.
     * @param startDate - startDate of the billing period.
     * @param endDate - endDate of the billing period.
     * @param paginationResult - PaginationResult object to be updated.
     * @param tenantDomain - Owning tenant of the billing.
     * @param exclusionDigest - digest of the billing exclusion list the billing was calculated with.
     *
     */
    void updateBillingInCache(PaginationResult paginationResult, String tenantDomain, Timestamp startDate, Timestamp endDate, String exclusionDigest) throws DeviceManagementException;

    /**
     * Fetches a billing object, calculated with the empty billing exclusion list, from billing-cache.
     * @param startDate - startDate of the billing period.
     * @param endDate - endDate of the billing period.
     * @param tenantDomain - Owning tenant of the billing.
     * @return Device object
     *
     */
    default PaginationResult getBillingFromCache(String tenantDomain, Timestamp startDate, Timestamp endDate) {
        return getBillingFromCache(tenantDomain, startDate, endDate, BillingExclusionList.EMPTY_DIGEST);
    }

    /**
     * Fetches a billing object from billing-cache.
     * @param startDate - startDate of the billing period.
     * @param endDate - endDate of the billing period.
     * @param tenantDomain - Owning tenant of the billing.
     * @param exclusionDigest - digest of the billing exclusion list the billing was calculated with.
     * @return Device object
     *
     */
    PaginationResult getBillingFromCache(String tenantDomain, Timestamp startDate, Timestamp endDate, String exclusionDigest);
}
