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
package io.entgra.device.mgt.core.device.mgt.api.jaxrs.beans;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import io.entgra.device.mgt.core.apimgt.webapp.publisher.dto.PermissionScopeMetadata;
import org.testng.Assert;
import org.testng.annotations.Test;
import org.wso2.carbon.user.mgt.common.UIPermissionNode;
import java.util.HashMap;
import java.util.Map;

public class RolePermissionTreeTest {
    @Test
    public void exposesPresentationOnlyForReturnedPathsAndPreservesTree() {
        UIPermissionNode root = new UIPermissionNode("/root", "Root", false);
        UIPermissionNode child = new UIPermissionNode("/root/view", "View", true);
        root.setNodeList(new UIPermissionNode[]{child});
        Map<String, PermissionScopeMetadata> metadata = new HashMap<>();
        metadata.put("/root/view", new PermissionScopeMetadata("dm:view", "View devices", "Read devices"));
        metadata.put("/not-visible", new PermissionScopeMetadata("secret:key", "Other", "Other"));
        RolePermissionTree result = new RolePermissionTree(root, metadata);
        Assert.assertEquals(result.getScopeMetadata().size(), 1);
        Assert.assertEquals(result.getResourcePath(), root.getResourcePath());
        Assert.assertSame(result.getNodeList()[0], child);
        Assert.assertTrue(result.getNodeList()[0].isSelected());
        JsonObject json = new Gson().toJsonTree(result).getAsJsonObject();
        Assert.assertTrue(json.has("nodeList"));
        Assert.assertTrue(json.has("isSelected"));
        JsonObject scope = json.getAsJsonObject("scopeMetadata").getAsJsonObject("/root/view");
        Assert.assertEquals(scope.size(), 3);
        Assert.assertEquals(scope.get("scopeKey").getAsString(), "dm:view");
        Assert.assertFalse(json.toString().contains("secret:key"));
        metadata.clear();
        Assert.assertEquals(result.getScopeMetadata().size(), 1);
    }

    @Test
    public void absentMetadataKeepsLegacyTreeUsable() {
        RolePermissionTree result = new RolePermissionTree(new UIPermissionNode("/root", "Root"), null);
        Assert.assertTrue(result.getScopeMetadata().isEmpty());
        Assert.assertEquals(result.getNodeList().length, 0);
    }
}
