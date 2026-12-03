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
import io.entgra.device.mgt.core.application.mgt.core.util.FileTransferServiceHelperUtil;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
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
            System.setProperty("java.io.tmpdir", previous);
            try (Stream<Path> paths = Files.walk(temporary)) {
                for (Path path : (Iterable<Path>) paths.sorted(Comparator.reverseOrder())::iterator) {
                    Files.delete(path);
                }
            }
        }
    }
}
