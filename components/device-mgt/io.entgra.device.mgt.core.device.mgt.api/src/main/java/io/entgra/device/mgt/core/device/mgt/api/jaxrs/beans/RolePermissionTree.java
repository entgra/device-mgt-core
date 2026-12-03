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

import io.entgra.device.mgt.core.apimgt.webapp.publisher.dto.PermissionScopeMetadata;
import org.wso2.carbon.user.mgt.common.UIPermissionNode;
import java.util.Map;
import java.util.HashMap;
import java.util.Collections;

/** Backward-compatible tree root with optional permission presentation metadata. */
public class RolePermissionTree extends UIPermissionNode {
    private final Map<String, PermissionScopeMetadata> scopeMetadata;

    public RolePermissionTree(UIPermissionNode root, Map<String, PermissionScopeMetadata> scopeMetadata) {
        setResourcePath(root.getResourcePath());
        setDisplayName(root.getDisplayName());
        setSelected(root.isSelected());
        setNodeList(root.getNodeList());
        Map<String, PermissionScopeMetadata> visible = new HashMap<>();
        collect(root, scopeMetadata, visible);
        this.scopeMetadata = Collections.unmodifiableMap(visible);
    }

    /**
     * Copies presentation metadata for {@code node} and its descendants into {@code visible}.
     * Only resource paths that exist in {@code source} are retained so the response map stays
     * limited to permissions present in this tree.
     *
     * @param node    current permission-tree node (null-safe)
     * @param source  full permission-path → scope metadata map from the publisher
     * @param visible accumulator of metadata entries that appear in this tree
     */
    private void collect(UIPermissionNode node, Map<String, PermissionScopeMetadata> source,
                         Map<String, PermissionScopeMetadata> visible) {
        if (node == null || source == null) {
            return;
        }
        if (source.containsKey(node.getResourcePath())) {
            visible.put(node.getResourcePath(), source.get(node.getResourcePath()));
        }
        for (UIPermissionNode child : node.getNodeList()) {
            collect(child, source, visible);
        }
    }

    public Map<String, PermissionScopeMetadata> getScopeMetadata() { return scopeMetadata; }
}
