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
package io.entgra.device.mgt.core.device.mgt.api.jaxrs.util;

import org.wso2.carbon.user.mgt.common.UIPermissionNode;

import java.util.Arrays;
import java.util.Comparator;

/** Deterministic alphabetical presentation of permission-tree siblings. */
public final class PermissionTreeOrdering {
    private static final Comparator<UIPermissionNode> ORDER = Comparator.nullsLast(
            Comparator.comparing(PermissionTreeOrdering::label, String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(PermissionTreeOrdering::label)
                    .thenComparing(node -> value(node.getResourcePath())));

    private PermissionTreeOrdering() {
    }

    /** Sorts siblings at every depth without changing permission identities or selection. */
    public static void sort(UIPermissionNode root) {
        if (root == null || root.getNodeList() == null) {
            return;
        }
        UIPermissionNode[] children = root.getNodeList();
        Arrays.sort(children, ORDER);
        root.setNodeList(children);
        for (UIPermissionNode child : children) {
            sort(child);
        }
    }

    private static String label(UIPermissionNode node) {
        String displayName = node.getDisplayName();
        return displayName == null || displayName.isEmpty() ? value(node.getResourcePath()) : displayName;
    }

    private static String value(String text) {
        return text == null ? "" : text;
    }
}
