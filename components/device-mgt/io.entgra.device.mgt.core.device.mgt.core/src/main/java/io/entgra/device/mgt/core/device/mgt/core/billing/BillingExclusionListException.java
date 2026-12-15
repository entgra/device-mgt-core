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

/**
 * Thrown when the value of the billing exclusion list is not a valid list of serial numbers.
 * <p>
 * {@link #getMessage()} may name the offending value and is meant for the caller who submitted it only.
 * {@link #getSafeMessage()} never holds a serial value and is the only text that may be written to a log.
 */
public class BillingExclusionListException extends Exception {

    private static final long serialVersionUID = 2163600000000000001L;

    private final String safeMessage;

    public BillingExclusionListException(String message, String safeMessage) {
        super(message);
        this.safeMessage = safeMessage;
    }

    public BillingExclusionListException(String message) {
        this(message, message);
    }

    /**
     * @return a description of the problem that contains no serial value
     */
    public String getSafeMessage() {
        return safeMessage;
    }
}
