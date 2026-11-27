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
package io.entgra.device.mgt.core.device.mgt.api.jaxrs.util;

import org.testng.Assert;
import org.testng.annotations.Test;
import org.wso2.carbon.user.mgt.common.UIPermissionNode;

import java.util.Arrays;
import java.util.Collections;
import java.util.Random;

public class PermissionTreeOrderingTest {
    @Test
    public void sortsCategoriesAndNestedPermissionsWithoutChangingGrants() {
        UIPermissionNode am = node("am", "Application management", false);
        UIPermissionNode and = node("and", "Android management", true);
        UIPermissionNode cm = node("cm", "Certificate management", true);
        UIPermissionNode dm = node("dm", "Device management", false);
        UIPermissionNode gm = node("gm", "Group management", true);
        UIPermissionNode ios = node("ios", "iOS management", false);
        UIPermissionNode add = node("and:ops:add", "Add", true);
        UIPermissionNode get = node("and:ops:get", "Get info", false);
        UIPermissionNode nested = node("and:ops", "Operations", true);
        nested.setNodeList(new UIPermissionNode[]{get, add});
        and.setNodeList(new UIPermissionNode[]{nested});
        UIPermissionNode root = node("/", "Root", false);
        UIPermissionNode[] expected = {and, am, cm, dm, gm, ios};
        // Android precedes Application by display name, regardless of scope key.
        for (int seed = 0; seed < 20; seed++) {
            UIPermissionNode[] input = expected.clone();
            Collections.shuffle(Arrays.asList(input), new Random(seed));
            root.setNodeList(input);
            PermissionTreeOrdering.sort(root);
            Assert.assertEquals(root.getNodeList(), expected);
            Assert.assertEquals(nested.getNodeList(), new UIPermissionNode[]{add, get});
            Assert.assertSame(and.getNodeList()[0], nested);
            Assert.assertTrue(add.isSelected());
            Assert.assertFalse(get.isSelected());
            Assert.assertEquals(add.getResourcePath(), "and:ops:add");
        }
    }

    @Test
    public void breaksLabelTiesAndFallsBackToIdentity() {
        UIPermissionNode upper = node("b", "Read", true);
        UIPermissionNode lower = node("a", "read", false);
        UIPermissionNode sameLabel = node("a", "Read", false);
        UIPermissionNode absent = node("Access", null, true);
        UIPermissionNode empty = node("Browse", "", false);
        UIPermissionNode root = node("/", "Root", false);
        root.setNodeList(new UIPermissionNode[]{lower, upper, empty, sameLabel, absent});
        PermissionTreeOrdering.sort(root);
        Assert.assertEquals(root.getNodeList(), new UIPermissionNode[]{absent, empty, sameLabel, upper, lower});
    }

    @Test
    public void acceptsEmptyAndNullTrees() {
        PermissionTreeOrdering.sort(null);
        UIPermissionNode root = node("/", "Root", false);
        PermissionTreeOrdering.sort(root);
        Assert.assertEquals(root.getNodeList().length, 0);
        root.setNodeList(new UIPermissionNode[]{null, node("leaf", "Leaf", false)});
        PermissionTreeOrdering.sort(root);
        Assert.assertEquals(root.getNodeList()[0].getResourcePath(), "leaf");
        Assert.assertNull(root.getNodeList()[1]);
    }

    private UIPermissionNode node(String path, String label, boolean selected) {
        UIPermissionNode node = new UIPermissionNode();
        node.setResourcePath(path);
        node.setDisplayName(label);
        node.setSelected(selected);
        node.setNodeList(new UIPermissionNode[0]);
        return node;
    }
}
