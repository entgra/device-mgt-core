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

package io.entgra.device.mgt.core.application.mgt.core.exception;

import io.entgra.device.mgt.core.application.mgt.common.exception.ApplicationManagementException;

/**
 * Rejection of an Android enterprise release because its APK or comparison package is invalid.
 */
public class AndroidPackageValidationException extends ApplicationManagementException {

    private static final long serialVersionUID = 1L;

    public enum Reason {
        APK_PACKAGE_INVALID("The APK does not contain a valid Android package name. Select a valid APK."),
        UPLOAD_NOT_FOUND("The staged APK is no longer available. Upload it again."),
        UPLOAD_NOT_READY("The APK upload is incomplete. Finish uploading or upload it again."),
        UPLOAD_REUPLOAD_REQUIRED("The APK upload could not be verified. Upload it again."),
        REFERENCE_PACKAGE_UNAVAILABLE(
                "The existing application package name could not be determined. Contact your administrator."),
        PACKAGE_MISMATCH(
                "The APK package name does not match this application. Select an APK for this application's package.");

        private final String message;

        Reason(String message) {
            this.message = message;
        }
    }

    private final Reason reason;

    public AndroidPackageValidationException(Reason reason) {
        super(reason.message);
        this.reason = reason;
    }

    public Reason getReason() {
        return reason;
    }
}
