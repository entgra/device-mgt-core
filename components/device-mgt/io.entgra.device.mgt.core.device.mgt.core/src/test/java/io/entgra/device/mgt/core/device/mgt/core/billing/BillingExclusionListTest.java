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

package io.entgra.device.mgt.core.device.mgt.core.billing;

import io.entgra.device.mgt.core.device.mgt.common.metadata.mgt.Metadata;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Supporting tests for the exclusion list rules shared by the metadata resource, billing and the billing cache.
 * Tasks: 21636-T02 (key, validation, redaction), 21636-T03 (serial normalization, parsing),
 * 21636-T04 (digest). Scenarios: BDE-AC-004, BDE-AC-009, BDE-AC-019, BDE-AC-020, BDE-AC-021.
 */
public class BillingExclusionListTest {

    @Test(description = "21636-T02 BDE-AC-020: every spelling of the key is recognised and resolved to the canonical key")
    public void testAliasesResolveToCanonicalKey() {
        Assert.assertEquals(BillingExclusionList.META_KEY, "BILLING_EXCLUDED_DEVICES");
        for (String alias : new String[]{"BILLING_EXCLUDED_DEVICES", "BILLING-EXCLUDED-DEVICES",
                "billing_excluded_devices", "Billing-Excluded-Devices", "Billing_Excluded-Devices"}) {
            Assert.assertTrue(BillingExclusionList.isExclusionKey(alias), alias);
            Assert.assertEquals(BillingExclusionList.canonicalKey(alias), "BILLING_EXCLUDED_DEVICES", alias);
        }
    }

    @Test(description = "21636-T02 BDE-AC-010: other keys are not touched by the alias resolution")
    public void testOtherKeysAreUnchanged() {
        for (String key : new String[]{"PER_DEVICE_COST", "BILLING_EXCLUDED_DEVICES_2", "BILLING EXCLUDED DEVICES",
                "X_BILLING_EXCLUDED_DEVICES", "", "billing.excluded.devices"}) {
            Assert.assertFalse(BillingExclusionList.isExclusionKey(key), key);
            Assert.assertEquals(BillingExclusionList.canonicalKey(key), key);
        }
        Assert.assertFalse(BillingExclusionList.isExclusionKey(null));
        Assert.assertNull(BillingExclusionList.canonicalKey(null));
    }

    @Test(description = "21636-T03 BDE-AC-004: a serial is trimmed and upper-cased, and blank or unknown is ignored")
    public void testNormalizeSerial() {
        Assert.assertEquals(BillingExclusionList.normalizeSerial("  sn-b "), "SN-B");
        Assert.assertEquals(BillingExclusionList.normalizeSerial("SN-C"), "SN-C");
        Assert.assertNull(BillingExclusionList.normalizeSerial(null));
        Assert.assertNull(BillingExclusionList.normalizeSerial(""));
        Assert.assertNull(BillingExclusionList.normalizeSerial("   "));
        Assert.assertNull(BillingExclusionList.normalizeSerial("unknown"));
        Assert.assertNull(BillingExclusionList.normalizeSerial(" UnKnown "));
        Assert.assertEquals(BillingExclusionList.normalizeSerial("\fFF-SN\f"), "FF-SN");
        Assert.assertEquals(BillingExclusionList.normalizeSerial("\u00A0NBSP-SN"), "\u00A0NBSP-SN");
        Assert.assertEquals(BillingExclusionList.normalizeSerial("\u00A0"), "\u00A0");
    }

    @Test(description = "21636-T03 BDE-AC-009: a valid list is accepted as submitted and parsed to normalized serials")
    public void testParseValidList() throws Exception {
        Set<String> serials = BillingExclusionList.parse("[\"sn-b \", \"SN-C\", \"sn-c\"]");
        Assert.assertEquals(serials, new LinkedHashSet<>(Arrays.asList("SN-B", "SN-C")));
        BillingExclusionList.validate("[\"sn-b \", \"SN-C\"]");
        Assert.assertTrue(BillingExclusionList.parse("[]").isEmpty());
    }

    @Test(description = "21636-T02 BDE-AC-009: every invalid value is rejected and the message names the offender")
    public void testValidationRejections() {
        assertRejected("not json", null);
        assertRejected("{\"a\":1}", null);
        assertRejected("", null);
        assertRejected("[\"SN-A\"] trailing", null);
        assertRejected("[\"\"]", "position 1");
        assertRejected("[\"SN-A\", \"  \"]", "position 2");
        assertRejected("[1]", "1");
        assertRejected("[\"SN-A\", null]", "position 2");
        assertRejected("[\"unknown\"]", "unknown");
        assertRejected("[\"SN-A\", \"Unknown\"]", "Unknown");
        assertRejected("[\"SN-A\", [\"x\"]]", "position 2");
    }

    @Test(description = "21636-T02 BDE-AC-009: the size limit is counted in UTF-8 bytes, not characters")
    public void testSizeLimitIsInBytes() throws Exception {
        // 2-byte characters: 20,000 of them are 40,000 characters of JSON text of 2 bytes each => 40,000 bytes of
        // content; use 3-byte characters so that the character count stays below the cap but the bytes exceed it.
        StringBuilder multibyte = new StringBuilder("[\"");
        for (int i = 0; i < 20000; i++) {
            multibyte.append('\u20AC'); // 3 bytes in UTF-8
        }
        multibyte.append("\"]");
        Assert.assertTrue(multibyte.length() < BillingExclusionList.MAX_SERIALIZED_BYTES);
        Assert.assertTrue(multibyte.toString().getBytes("UTF-8").length > BillingExclusionList.MAX_SERIALIZED_BYTES);
        try {
            BillingExclusionList.validate(multibyte.toString());
            Assert.fail("The oversize list must be rejected");
        } catch (BillingExclusionListException e) {
            Assert.assertTrue(e.getMessage().contains("60000"), e.getMessage());
        }

        // Exactly the cap in ASCII is accepted.
        StringBuilder ok = new StringBuilder("[\"");
        while (ok.length() < BillingExclusionList.MAX_SERIALIZED_BYTES - 2) {
            ok.append('A');
        }
        ok.append("\"]");
        Assert.assertEquals(ok.toString().getBytes("UTF-8").length, BillingExclusionList.MAX_SERIALIZED_BYTES);
        BillingExclusionList.validate(ok.toString());
    }

    @Test(description = "21636-T03 BDE-AC-008: a stored value that is not a valid list cannot be parsed")
    public void testParseFailsClosed() {
        for (String value : new String[]{"not json", "{\"a\":1}", "[1]", "[\"SN\", 2]", "[\"unknown\"]", null}) {
            try {
                BillingExclusionList.parse(value);
                Assert.fail("Must not parse: " + value);
            } catch (BillingExclusionListException expected) {
                // expected
            }
        }
    }

    @Test(description = "21636-T04 BDE-AC-021: the digest ignores order, case and padding, and absent equals empty")
    public void testDigest() throws Exception {
        String a = BillingExclusionList.digest(BillingExclusionList.parse("[\"SN-B\", \"SN-C\"]"));
        String b = BillingExclusionList.digest(BillingExclusionList.parse("[\" sn-c\", \"sn-b \", \"SN-B\"]"));
        Assert.assertEquals(a, b);
        Assert.assertNotEquals(a, BillingExclusionList.digest(BillingExclusionList.parse("[\"SN-B\"]")));
        Assert.assertEquals(BillingExclusionList.digest(Collections.<String>emptySet()),
                BillingExclusionList.digest(BillingExclusionList.parse("[]")));
        Assert.assertEquals(BillingExclusionList.digest(Collections.<String>emptySet()),
                BillingExclusionList.EMPTY_DIGEST);
        Assert.assertNotEquals(a, BillingExclusionList.EMPTY_DIGEST);
    }

    @Test(description = "21636-T02 BDE-AC-019: the description used by the service logs never holds a serial")
    public void testDescribeRedactsTheList() {
        Metadata exclusion = new Metadata();
        exclusion.setMetaKey("BILLING_EXCLUDED_DEVICES");
        exclusion.setMetaValue("[\"SN-LOGCHECK-1\",\"SN-LOGCHECK-2\"]");
        String described = BillingExclusionList.describe(exclusion);
        Assert.assertFalse(described.contains("SN-LOGCHECK"), described);
        Assert.assertTrue(described.contains("BILLING_EXCLUDED_DEVICES"), described);
        Assert.assertTrue(described.contains("2"), described);

        Metadata alias = new Metadata();
        alias.setMetaKey("billing-excluded-devices");
        alias.setMetaValue("[\"SN-LOGCHECK-1\"]");
        Assert.assertFalse(BillingExclusionList.describe(alias).contains("SN-LOGCHECK"));

        Metadata unreadable = new Metadata();
        unreadable.setMetaKey("BILLING_EXCLUDED_DEVICES");
        unreadable.setMetaValue("SN-LOGCHECK-1 not json");
        Assert.assertFalse(BillingExclusionList.describe(unreadable).contains("SN-LOGCHECK"));

        Metadata other = new Metadata();
        other.setMetaKey("OTHER");
        other.setMetaValue("plain-value");
        Assert.assertEquals(BillingExclusionList.describe(other), other.toString());
    }

    private void assertRejected(String value, String mustContain) {
        try {
            BillingExclusionList.validate(value);
            Assert.fail("Must be rejected: " + value);
        } catch (BillingExclusionListException e) {
            if (mustContain != null) {
                Assert.assertTrue(e.getMessage().contains(mustContain),
                        "Message '" + e.getMessage() + "' must contain '" + mustContain + "'");
            }
            Assert.assertNotNull(e.getSafeMessage());
        }
    }
}
