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

package io.entgra.device.mgt.core.device.mgt.core.cache;

import io.entgra.device.mgt.core.device.mgt.core.billing.BillingExclusionList;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.sql.Timestamp;
import java.util.Collections;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Direct comparison of billing cache keys. Task: 21636-T04. Scenario: BDE-AC-021 (UT-22).
 */
public class BillingCacheKeyTest {

    private static final Timestamp START = Timestamp.valueOf("2026-01-01 00:00:00");
    private static final Timestamp END_1 = Timestamp.valueOf("2026-03-31 23:59:59");
    private static final Timestamp END_2 = Timestamp.valueOf("2026-06-30 23:59:59");

    private static String digestOf(String... serials) throws Exception {
        StringBuilder json = new StringBuilder("[");
        for (int i = 0; i < serials.length; i++) {
            json.append(i == 0 ? "" : ",").append('"').append(serials[i]).append('"');
        }
        return BillingExclusionList.digest(BillingExclusionList.parse(json.append(']').toString()));
    }

    @Test(description = "21636-T04 BDE-AC-021 UT-22: keys that differ only in the end date are not equal")
    public void testEndDateTakesPartInEquality() throws Exception {
        String digest = digestOf("SN-B");
        BillingCacheKey r1 = new BillingCacheKey("carbon.super", START, END_1, digest);
        BillingCacheKey r2 = new BillingCacheKey("carbon.super", START, END_2, digest);
        Assert.assertNotEquals(r1, r2);
        Assert.assertNotEquals(r2, r1);
        Assert.assertEquals(r1, new BillingCacheKey("carbon.super", START, END_1, digest));
        Assert.assertEquals(r1.hashCode(), new BillingCacheKey("carbon.super", START, END_1, digest).hashCode());
    }

    @Test(description = "21636-T04 BDE-AC-021 UT-22: each of tenant, start, end and digest alone makes keys differ")
    public void testEveryPartTakesPartInEquality() throws Exception {
        String digest = digestOf("SN-B");
        BillingCacheKey base = new BillingCacheKey("carbon.super", START, END_1, digest);
        Set<BillingCacheKey> keys = new HashSet<>();
        keys.add(base);
        keys.add(new BillingCacheKey("acme.com", START, END_1, digest));
        keys.add(new BillingCacheKey("carbon.super", Timestamp.valueOf("2026-01-02 00:00:00"), END_1, digest));
        keys.add(new BillingCacheKey("carbon.super", START, END_2, digest));
        keys.add(new BillingCacheKey("carbon.super", START, END_1, digestOf("SN-C")));
        Assert.assertEquals(keys.size(), 5);
        Assert.assertNotEquals(base, null);
        Assert.assertNotEquals(base, "carbon.super");
    }

    @Test(description = "21636-T04 BDE-AC-021 UT-22: the same serials in another order, case or padding give equal keys")
    public void testEqualEffectiveListsGiveEqualKeys() throws Exception {
        BillingCacheKey a = new BillingCacheKey("carbon.super", START, END_1, digestOf("SN-B", "SN-C"));
        BillingCacheKey b = new BillingCacheKey("carbon.super", START, END_1, digestOf(" sn-c ", "sn-b"));
        Assert.assertEquals(a, b);
        Assert.assertEquals(a.hashCode(), b.hashCode());
    }

    @Test(description = "21636-T04 BDE-AC-021 UT-22: an absent list and an empty list give equal keys")
    public void testAbsentAndEmptyListGiveEqualKeys() throws Exception {
        BillingCacheKey absent = new BillingCacheKey("carbon.super", START, END_1,
                BillingExclusionList.digest(Collections.<String>emptySet()));
        BillingCacheKey empty = new BillingCacheKey("carbon.super", START, END_1, digestOf());
        Assert.assertEquals(absent, empty);
        Assert.assertEquals(absent.hashCode(), empty.hashCode());
    }

    @Test(description = "21636-T04 BDE-AC-021 UT-22: different effective lists never give the same digest, also when a "
            + "serial holds a line break or a separator-like text")
    public void testDifferentEffectiveListsGiveDifferentDigests() {
        Set<String> oneWithBreak = new LinkedHashSet<>(Collections.singletonList("A\nB"));
        Set<String> two = new LinkedHashSet<>(Arrays.asList("A", "B"));
        Assert.assertNotEquals(BillingExclusionList.digest(oneWithBreak), BillingExclusionList.digest(two));
        Assert.assertNotEquals(
                new BillingCacheKey("carbon.super", START, END_1, BillingExclusionList.digest(oneWithBreak)),
                new BillingCacheKey("carbon.super", START, END_1, BillingExclusionList.digest(two)));
        Set<String> withLengthLikeText = new LinkedHashSet<>(Collections.singletonList("1:A\n1:B"));
        Assert.assertNotEquals(BillingExclusionList.digest(withLengthLikeText), BillingExclusionList.digest(two));
        Assert.assertNotEquals(BillingExclusionList.digest(new LinkedHashSet<>(Arrays.asList("AB", "C"))),
                BillingExclusionList.digest(new LinkedHashSet<>(Arrays.asList("A", "BC"))));
        // the same effective list in another insertion order still gives the same digest
        Assert.assertEquals(BillingExclusionList.digest(new LinkedHashSet<>(Arrays.asList("B", "A"))),
                BillingExclusionList.digest(two));
    }
}
