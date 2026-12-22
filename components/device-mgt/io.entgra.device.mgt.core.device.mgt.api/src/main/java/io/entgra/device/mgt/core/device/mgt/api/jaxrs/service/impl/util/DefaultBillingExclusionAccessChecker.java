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

import io.entgra.device.mgt.core.device.mgt.api.jaxrs.util.DeviceMgtAPIUtils;
import io.entgra.device.mgt.core.device.mgt.core.permission.mgt.PermissionUtils;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.wso2.carbon.CarbonConstants;
import org.wso2.carbon.base.MultitenantConstants;
import org.wso2.carbon.context.PrivilegedCarbonContext;
import org.wso2.carbon.user.api.UserRealm;
import org.wso2.carbon.user.api.UserStoreException;

/**
 * The checker used by the metadata resource. The permission is checked in the user realm of the caller's tenant, in
 * the same way as other permission checks in the server code, and a failure to check refuses the caller.
 */
public class DefaultBillingExclusionAccessChecker implements BillingExclusionAccessChecker {

    private static final Log log = LogFactory.getLog(DefaultBillingExclusionAccessChecker.class);

    /**
     * Permission of the Billing administration (Usage) page.
     */
    public static final String USAGE_VIEW_PERMISSION = "/device-mgt/admin/devices/usage/view";

    @Override
    public boolean isSuperTenantCaller() {
        return PrivilegedCarbonContext.getThreadLocalCarbonContext().getTenantId(true)
                == MultitenantConstants.SUPER_TENANT_ID;
    }

    @Override
    public boolean isPermitted() {
        if (!isSuperTenantCaller()) {
            return false;
        }
        try {
            PrivilegedCarbonContext context = PrivilegedCarbonContext.getThreadLocalCarbonContext();
            String username = context.getUsername();
            if (username == null) {
                return false;
            }
            UserRealm userRealm = DeviceMgtAPIUtils.getRealmService().getTenantUserRealm(context.getTenantId(true));
            if (userRealm == null || userRealm.getAuthorizationManager() == null) {
                return false;
            }
            return userRealm.getAuthorizationManager().isUserAuthorized(removeTenantDomain(username),
                    PermissionUtils.getAbsolutePermissionPath(USAGE_VIEW_PERMISSION),
                    CarbonConstants.UI_PERMISSION_ACTION);
        } catch (UserStoreException | RuntimeException e) {
            log.error("Error occurred while checking the Billing administration permission of the caller", e);
            return false;
        }
    }

    private static String removeTenantDomain(String username) {
        String tenantDomain = PrivilegedCarbonContext.getThreadLocalCarbonContext().getTenantDomain();
        if (tenantDomain != null && username.endsWith("@" + tenantDomain)) {
            return username.substring(0, username.lastIndexOf('@'));
        }
        return username;
    }
}
