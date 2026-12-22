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

import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import io.entgra.device.mgt.core.device.mgt.common.PaginationRequest;
import io.entgra.device.mgt.core.device.mgt.common.metadata.mgt.Metadata;
import io.entgra.device.mgt.core.device.mgt.core.DeviceManagementConstants;

import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/**
 * Rules of the global billing exclusion list: the metadata entry that holds the serial numbers of the devices that
 * are left out of the Usage report (ticket 21636).
 * <p>
 * The list is stored in one super-tenant metadata entry under {@link #META_KEY}. The value is a JSON array of
 * serial strings. This class holds the rules that the metadata resource, the metadata service, the billing
 * calculation and the billing cache share: the key and its aliases, the validation of a submitted value, the
 * normalization of serials, the digest that separates cache entries, and the redaction of the value for logs.
 */
public final class BillingExclusionList {

    /**
     * The canonical metadata key of the exclusion list.
     */
    public static final String META_KEY = DeviceManagementConstants.MetadataKeys.META_KEY_BILLING_EXCLUDED_DEVICES;

    /**
     * The largest accepted size of the serialized list, counted in UTF-8 bytes.
     */
    public static final int MAX_SERIALIZED_BYTES = 60000;

    /**
     * Digest of the empty list. An absent list and the list {@code []} have this digest.
     */
    public static final String EMPTY_DIGEST = "";

    /**
     * Name of the {@link PaginationRequest} property that holds the metadata keys to leave out of a list or search.
     */
    public static final String HIDDEN_KEYS_PROPERTY = "billing.hidden.meta.keys";

    private static final String UNKNOWN_SERIAL = "UNKNOWN";

    private BillingExclusionList() {
        throw new AssertionError();
    }

    /**
     * Tells whether the given key is the exclusion list key in any accepted spelling: the canonical key, or the
     * same name with hyphens for underscores, in any letter case.
     */
    public static boolean isExclusionKey(String key) {
        return key != null && key.replace('-', '_').equalsIgnoreCase(META_KEY);
    }

    /**
     * Resolves every spelling of the exclusion list key to the canonical key. Any other key is returned unchanged.
     */
    public static String canonicalKey(String key) {
        return isExclusionKey(key) ? META_KEY : key;
    }

    /**
     * Normalizes a serial number for comparison: trimmed and upper-cased.
     *
     * @return the normalized serial, or {@code null} when the value is null, blank or the placeholder
     * {@code unknown} in any letter case, none of which can name a device
     */
    public static String normalizeSerial(String serial) {
        if (serial == null) {
            return null;
        }
        String normalized = serial.trim().toUpperCase(Locale.ROOT);
        if (normalized.isEmpty() || UNKNOWN_SERIAL.equals(normalized)) {
            return null;
        }
        return normalized;
    }

    /**
     * Checks a value submitted for the exclusion list: a JSON array of non-blank strings, none of them the
     * placeholder {@code unknown}, with a serialized size of at most {@link #MAX_SERIALIZED_BYTES} UTF-8 bytes.
     *
     * @throws BillingExclusionListException if the value is not acceptable
     */
    public static void validate(String metaValue) throws BillingExclusionListException {
        if (metaValue == null) {
            throw new BillingExclusionListException("The value of " + META_KEY + " must be a JSON array of "
                    + "serial strings.");
        }
        int bytes = metaValue.getBytes(StandardCharsets.UTF_8).length;
        if (bytes > MAX_SERIALIZED_BYTES) {
            throw new BillingExclusionListException("The list is too large: its serialized size is " + bytes
                    + " bytes and the limit is " + MAX_SERIALIZED_BYTES + " bytes.");
        }
        readSerials(metaValue);
    }

    /**
     * Reads a stored list into the set of normalized serials. The same shape rules as for a submitted value apply,
     * so that a value that could not have been saved is not silently accepted by billing. The size limit is
     * not applied to a stored value.
     *
     * @throws BillingExclusionListException if the value is null or not a valid list
     */
    public static Set<String> parse(String metaValue) throws BillingExclusionListException {
        if (metaValue == null) {
            throw new BillingExclusionListException("The value of " + META_KEY + " must be a JSON array of "
                    + "serial strings.");
        }
        Set<String> serials = new LinkedHashSet<>();
        for (String raw : readSerials(metaValue)) {
            serials.add(normalizeSerial(raw));
        }
        return serials;
    }

    private static List<String> readSerials(String metaValue) throws BillingExclusionListException {
        List<String> serials = new ArrayList<>();
        String notAnArray = "The value of " + META_KEY + " must be a JSON array of serial strings.";
        try (JsonReader reader = new JsonReader(new StringReader(metaValue))) {
            reader.setLenient(false);
            if (reader.peek() != JsonToken.BEGIN_ARRAY) {
                throw new BillingExclusionListException(notAnArray);
            }
            reader.beginArray();
            int position = 0;
            while (reader.hasNext()) {
                position++;
                JsonToken token = reader.peek();
                if (token == JsonToken.STRING) {
                    String serial = reader.nextString();
                    if (serial.trim().isEmpty()) {
                        throw new BillingExclusionListException("The serial at position " + position
                                + " is blank.");
                    }
                    if (UNKNOWN_SERIAL.equals(serial.trim().toUpperCase(Locale.ROOT))) {
                        throw new BillingExclusionListException("The serial '" + serial + "' at position "
                                + position + " is the placeholder 'unknown', which is not accepted.",
                                "The serial at position " + position + " is the placeholder 'unknown', which is "
                                        + "not accepted.");
                    }
                    serials.add(serial);
                } else {
                    String offender;
                    if (token == JsonToken.NUMBER) {
                        offender = reader.nextString();
                    } else if (token == JsonToken.BOOLEAN) {
                        offender = String.valueOf(reader.nextBoolean());
                    } else if (token == JsonToken.NULL) {
                        reader.nextNull();
                        offender = "null";
                    } else {
                        reader.skipValue();
                        offender = token == JsonToken.BEGIN_OBJECT ? "an object" : "an array";
                    }
                    throw new BillingExclusionListException("The element at position " + position
                            + " is not a string: " + offender + ".",
                            "The element at position " + position + " is not a string.");
                }
            }
            reader.endArray();
            if (reader.peek() != JsonToken.END_DOCUMENT) {
                throw new BillingExclusionListException(notAnArray);
            }
        } catch (IOException | IllegalStateException | NumberFormatException e) {
            throw new BillingExclusionListException(notAnArray + " The value is not valid JSON.",
                    notAnArray + " The value is not valid JSON.");
        }
        return serials;
    }

    /**
     * Digest of the effective list. The set is sorted so that the order of the list does not matter. The input
     * is the set of normalized serials, so the case and the padding of the submitted serials do not matter either.
     * Each serial is written as its length, a colon and the serial, so the input can be read back in only one way:
     * a serial may contain any character, including a line break, and must not be confusable with two serials.
     *
     * @return {@link #EMPTY_DIGEST} for an empty set, a hexadecimal SHA-256 value otherwise
     */
    public static String digest(Set<String> normalizedSerials) {
        if (normalizedSerials == null || normalizedSerials.isEmpty()) {
            return EMPTY_DIGEST;
        }
        StringBuilder joined = new StringBuilder();
        for (String serial : new TreeSet<>(normalizedSerials)) {
            joined.append(serial.length()).append(':').append(serial);
        }
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(joined.toString().getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            // SHA-256 is required of every Java platform
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    /**
     * Describes a metadata entry for a log line. The value of the exclusion list is replaced by the number of
     * serials, every other entry is described as before.
     */
    public static String describe(Metadata metadata) {
        if (metadata == null || !isExclusionKey(metadata.getMetaKey())) {
            return String.valueOf(metadata);
        }
        String entries;
        try {
            entries = String.valueOf(parse(metadata.getMetaValue()).size());
        } catch (BillingExclusionListException e) {
            entries = "unreadable";
        }
        return "metadata {metaKey='" + metadata.getMetaKey() + "', serials=" + entries + "}";
    }

    /**
     * Marks a list or search request so that the exclusion list entry is left out of the result, of its count
     * and of its pages.
     */
    public static void hideFrom(PaginationRequest request) {
        request.setProperty(HIDDEN_KEYS_PROPERTY, Collections.singleton(META_KEY));
    }

    /**
     * @return {@code true} if the request leaves the exclusion list entry out
     */
    public static boolean isHidden(PaginationRequest request) {
        return hiddenKeys(request).contains(META_KEY);
    }

    /**
     * @return the metadata keys the request leaves out of a list or search, never null
     */
    @SuppressWarnings("unchecked")
    public static Set<String> hiddenKeys(PaginationRequest request) {
        Object value = request == null ? null : request.getProperty(HIDDEN_KEYS_PROPERTY);
        if (value instanceof Set) {
            return (Set<String>) value;
        }
        return Collections.emptySet();
    }
}
