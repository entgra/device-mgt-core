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

package io.entgra.device.mgt.core.device.mgt.api.jaxrs.service.impl.util;

/**
 * Decides who may use the billing exclusion list (ticket 21636): a caller in the super tenant who holds the
 * Billing administration permission {@code /device-mgt/admin/devices/usage/view}. The decision is made on the server
 * for every use of the exclusion key, whatever scopes the caller's token carries.
 */
public interface BillingExclusionAccessChecker {

    /**
     * @return {@code true} if the current caller belongs to the super tenant
     */
    boolean isSuperTenantCaller();

    /**
     * @return {@code true} if the current caller belongs to the super tenant and holds the Billing administration
     * permission. A failure to decide is {@code false}.
     */
    boolean isPermitted();
}
