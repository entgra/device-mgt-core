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

package io.entgra.device.mgt.core.application.mgt.core;

import io.entgra.device.mgt.core.application.mgt.common.ApplicationType;
import io.entgra.device.mgt.core.application.mgt.common.FileDescriptor;
import io.entgra.device.mgt.core.application.mgt.common.FileMetaEntry;
import io.entgra.device.mgt.core.application.mgt.core.exception.AndroidPackageValidationException;
import io.entgra.device.mgt.core.application.mgt.core.exception.AndroidPackageValidationException.Reason;
import io.entgra.device.mgt.core.application.mgt.core.util.FileTransferServiceHelperUtil;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

public class FileTransferTypeTest {
    @Test
    public void uploadTypeSurvivesDiskMetadataAndLegacyIsNotInferred() throws Exception {
        Path temporary = Files.createTempDirectory("uem-12201-");
        String previous = System.getProperty("java.io.tmpdir");
        try {
            System.setProperty("java.io.tmpdir", temporary.toString());
            FileTransferServiceHelperUtil.createDefaultRootStructure();
            List<String> types = new ArrayList<>();
            for (ApplicationType applicationType : ApplicationType.values()) {
                types.add(applicationType.name());
            }
            types.add(null);
            for (String type : types) {
                FileMetaEntry metadata = new FileMetaEntry();
                metadata.setFileName("fixture");
                metadata.setExtension("apk");
                metadata.setSize(0);
                metadata.setApplicationType(type);
                Path holder = FileTransferServiceHelperUtil.createNewArtifactHolder(metadata);
                FileDescriptor descriptor = new FileDescriptor();
                FileTransferServiceHelperUtil.populateFileDescriptor(holder.getFileName().toString(), descriptor);
                try (java.io.InputStream ignored = descriptor.getFile()) {
                    Assert.assertEquals(descriptor.getApplicationType(), type);
                }
            }
        } finally {
            removeFixture(temporary, previous);
        }
    }

    // 21691-T04: UT-17.
    @Test
    public void precheckRequiresAnExistingCompletedPublisherApkOwnedByTenant() throws Exception {
        Path temporary = Files.createTempDirectory("uem-21691-");
        String previous = System.getProperty("java.io.tmpdir");
        try {
            System.setProperty("java.io.tmpdir", temporary.toString());
            FileTransferServiceHelperUtil.createDefaultRootStructure();
            byte[] contents = {1, 2, 3};
            FileMetaEntry metadata = new FileMetaEntry();
            metadata.setFileName("fixture");
            metadata.setExtension("apk");
            metadata.setApplicationType(ApplicationType.ENTERPRISE.name());
            metadata.setSize(contents.length);
            Path holder = FileTransferServiceHelperUtil.createNewArtifactHolder(metadata, 41);
            UUID ownedUpload = UUID.fromString(holder.getFileName().toString());
            assertRejected(ownedUpload, 41, Reason.UPLOAD_NOT_READY);
            assertRejected(ownedUpload, 42, Reason.UPLOAD_NOT_FOUND);
            assertRejected(UUID.randomUUID(), 41, Reason.UPLOAD_NOT_FOUND);

            Files.write(holder.resolve("fixture.apk"), contents);
            try (InputStream apk = FileTransferServiceHelperUtil.openPublisherAndroidApk(ownedUpload, 41)) {
                Assert.assertEquals(apk.readAllBytes(), contents);
            }
            Path legacy = FileTransferServiceHelperUtil.createNewArtifactHolder(metadata);
            assertRejected(UUID.fromString(legacy.getFileName().toString()), 41, Reason.UPLOAD_REUPLOAD_REQUIRED);

            metadata.setExtension("ipa");
            Path nonApk = FileTransferServiceHelperUtil.createNewArtifactHolder(metadata, 41);
            assertRejected(UUID.fromString(nonApk.getFileName().toString()), 41, Reason.APK_PACKAGE_INVALID);
        } finally {
            removeFixture(temporary, previous);
        }
    }

    private void assertRejected(UUID uploadId, int tenantId, Reason expected) throws Exception {
        try (InputStream ignored = FileTransferServiceHelperUtil.openPublisherAndroidApk(uploadId, tenantId)) {
            Assert.fail("Expected staging rejection: " + expected);
        } catch (AndroidPackageValidationException e) {
            Assert.assertEquals(e.getReason(), expected);
        }
    }

    private void removeFixture(Path temporary, String previous) throws Exception {
        System.setProperty("java.io.tmpdir", previous);
        try (Stream<Path> paths = Files.walk(temporary)) {
            for (Path path : (Iterable<Path>) paths.sorted(Comparator.reverseOrder())::iterator) {
                Files.delete(path);
            }
        }
    }
}
