/*
 *  Copyright (c) 2018 - 2024, Entgra (Pvt) Ltd. (http://www.entgra.io) All Rights Reserved.
 *
 * Entgra (Pvt) Ltd. licenses this file to you under the Apache License,
 * Version 2.0 (the "License"); you may not use this file except
 * in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied. See the License for the
 * specific language governing permissions and limitations
 * under the License.
 *
 */

package io.entgra.device.mgt.core.application.mgt.core.util;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import io.entgra.device.mgt.core.application.mgt.common.ApplicationType;
import io.entgra.device.mgt.core.application.mgt.common.ChunkDescriptor;
import io.entgra.device.mgt.core.application.mgt.common.FileDescriptor;
import io.entgra.device.mgt.core.application.mgt.common.FileMetaEntry;
import io.entgra.device.mgt.core.application.mgt.common.exception.ApplicationStorageManagementException;
import io.entgra.device.mgt.core.application.mgt.core.exception.AndroidPackageValidationException;
import io.entgra.device.mgt.core.application.mgt.core.exception.AndroidPackageValidationException.Reason;
import io.entgra.device.mgt.core.application.mgt.core.exception.FileTransferServiceHelperUtilException;
import io.entgra.device.mgt.core.application.mgt.core.internal.DataHolder;
import io.entgra.device.mgt.core.device.mgt.common.exceptions.NotFoundException;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.Objects;
import java.util.UUID;

public class FileTransferServiceHelperUtil {
    private static final Log log = LogFactory.getLog(FileTransferServiceHelperUtil.class);
    private static final String ROOT = "iot-artifact-holder";
    private static final String SYSTEM_PROPERTY_TEMP_DIR = "java.io.tmpdir";
    private static final String META_ENTRY_FILE_NAME = ".meta.json";
    private static final String PUBLISHER_TENANT_ID = "publisherTenantId";
    private static final String CATEGORY_ICON_ROOT = "category-icons";
    private static final String CARBON_HOME = "carbon.home";
    private static final Gson gson = new Gson();
    public static void createDefaultRootStructure() throws FileTransferServiceHelperUtilException {
        try {
            Path root = Paths.get(System.getProperty(SYSTEM_PROPERTY_TEMP_DIR), ROOT);
            if (Files.notExists(root)) {
                setMinimumPermissions(Files.createDirectory(root));
            }

            if (!Files.isDirectory(root)) {
                throw new FileTransferServiceHelperUtilException(root.toAbsolutePath() + " is not a directory");
            }
            setMinimumPermissions(root);
        } catch (IOException e) {
            String msg = "Error encountered while creating default artifact root structure";
            log.error(msg, e);
            throw new FileTransferServiceHelperUtilException(msg, e);
        }
    }

    public static Path createNewArtifactHolder(FileMetaEntry fileMetaEntry) throws FileTransferServiceHelperUtilException {
        return createNewArtifactHolder(fileMetaEntry, null);
    }

    public static Path createNewArtifactHolder(FileMetaEntry fileMetaEntry, Integer publisherTenantId)
            throws FileTransferServiceHelperUtilException {
        try {
            Path artifactHolder = Paths.get(System.getProperty(SYSTEM_PROPERTY_TEMP_DIR), ROOT, UUID.randomUUID().toString());
            if (Files.exists(artifactHolder)) {
                throw new FileTransferServiceHelperUtilException("Artifact holder already exists in " + artifactHolder);
            }
            setMinimumPermissions(Files.createDirectory(artifactHolder));
            createMetaEntry(fileMetaEntry, artifactHolder, publisherTenantId);
            createArtifactFile(fileMetaEntry, artifactHolder);
            return artifactHolder;
        } catch (IOException e) {
            String msg = "Error occurred while creating artifact holder";
            log.error(msg, e);
            throw new FileTransferServiceHelperUtilException(msg, e);
        }
    }

    public static void populateChunkDescriptor(String artifactHolder, InputStream chunk, ChunkDescriptor chunkDescriptor)
            throws FileTransferServiceHelperUtilException, NotFoundException {
        Path holder = locateArtifactHolder(artifactHolder);
        Path metaEntry = locateMetaEntry(holder);
        chunkDescriptor.setChunk(chunk);
        FileDescriptor fileDescriptor = new FileDescriptor();
        populateFileDescriptor(metaEntry, holder, fileDescriptor);
        chunkDescriptor.setAssociateFileDescriptor(fileDescriptor);
    }

    public static void populateFileDescriptor(String artifactHolder, FileDescriptor fileDescriptor)
            throws FileTransferServiceHelperUtilException, NotFoundException {
        Path holder = locateArtifactHolder(artifactHolder);
        Path metaEntry = locateMetaEntry(holder);
        populateFileDescriptor(metaEntry, holder, fileDescriptor);
    }

    public static void populateFileDescriptor(Path metaEntry, Path artifactHolder, FileDescriptor fileDescriptor) throws FileTransferServiceHelperUtilException {
        try {
            JsonObject metadata = gson.fromJson(Files.readString(metaEntry, StandardCharsets.UTF_8), JsonObject.class);
            FileMetaEntry fileMetaEntry = gson.fromJson(metadata, FileMetaEntry.class);
            if (metadata.has(PUBLISHER_TENANT_ID)) {
                fileDescriptor.setPublisherTenantId(metadata.get(PUBLISHER_TENANT_ID).getAsInt());
            }
            fileDescriptor.setApplicationType(fileMetaEntry.getApplicationType());
            fileDescriptor.setFileName(fileMetaEntry.getFileName());
            fileDescriptor.setActualFileSize(fileMetaEntry.getSize());
            fileDescriptor.setFullQualifiedName(fileMetaEntry.getFileName() + "." + fileMetaEntry.getExtension());
            Path artifact = artifactHolder.resolve(fileDescriptor.getFullQualifiedName());
            fileDescriptor.setAbsolutePath(artifact.toAbsolutePath().toString());
            fileDescriptor.setExtension(fileMetaEntry.getExtension());
            fileDescriptor.setFile(Files.newInputStream(artifact));
        } catch (IOException e) {
            String msg = "Error encountered while populating chuck descriptor";
            log.error(msg, e);
            throw new FileTransferServiceHelperUtilException(msg, e);
        }
    }

    /**
     * Open a completed local APK after checking the server-recorded Publisher tenant.
     */
    public static InputStream openPublisherAndroidApk(UUID uploadId, int tenantId)
            throws AndroidPackageValidationException, FileTransferServiceHelperUtilException {
        Path holder = Paths.get(System.getProperty(SYSTEM_PROPERTY_TEMP_DIR), ROOT, uploadId.toString()).normalize();
        Path metadataPath = holder.resolve(META_ENTRY_FILE_NAME);
        if (!Files.isDirectory(holder, LinkOption.NOFOLLOW_LINKS)
                || !Files.isRegularFile(metadataPath, LinkOption.NOFOLLOW_LINKS)) {
            throw new AndroidPackageValidationException(Reason.UPLOAD_NOT_FOUND);
        }

        try {
            JsonObject metadata = gson.fromJson(
                    Files.readString(metadataPath, StandardCharsets.UTF_8), JsonObject.class);
            if (metadata == null || !metadata.has(PUBLISHER_TENANT_ID)) {
                throw new AndroidPackageValidationException(Reason.UPLOAD_REUPLOAD_REQUIRED);
            }
            if (metadata.get(PUBLISHER_TENANT_ID).getAsInt() != tenantId) {
                throw new AndroidPackageValidationException(Reason.UPLOAD_NOT_FOUND);
            }

            FileMetaEntry entry = gson.fromJson(metadata, FileMetaEntry.class);
            if (!ApplicationType.ENTERPRISE.name().equals(entry.getApplicationType())
                    || !"apk".equalsIgnoreCase(entry.getExtension())) {
                throw new AndroidPackageValidationException(Reason.APK_PACKAGE_INVALID);
            }

            Path artifact = holder.resolve(entry.getFileName() + "." + entry.getExtension()).normalize();
            if (!holder.equals(artifact.getParent()) || !Files.isRegularFile(artifact, LinkOption.NOFOLLOW_LINKS)) {
                throw new AndroidPackageValidationException(Reason.UPLOAD_NOT_FOUND);
            }
            if (entry.getSize() <= 0 || Files.size(artifact) != entry.getSize()) {
                throw new AndroidPackageValidationException(Reason.UPLOAD_NOT_READY);
            }
            return Files.newInputStream(artifact, LinkOption.NOFOLLOW_LINKS);
        } catch (IOException | JsonParseException | IllegalStateException | NumberFormatException e) {
            throw new FileTransferServiceHelperUtilException("Unable to open the staged Android APK", e);
        }
    }

    private static Path locateArtifactHolder(String artifactHolder) throws FileTransferServiceHelperUtilException, NotFoundException {
        Path holder = Paths.get(System.getProperty(SYSTEM_PROPERTY_TEMP_DIR), ROOT, artifactHolder);
        if (Files.notExists(holder)) {
            throw new NotFoundException(holder.toAbsolutePath() + " is not exists");
        }

        if (!Files.isDirectory(holder)) {
            throw new FileTransferServiceHelperUtilException(holder.toFile().getAbsolutePath() + " is not a directory");
        }
        return holder;
    }

    private static Path locateMetaEntry(Path artifactHolder) throws FileTransferServiceHelperUtilException {
        Path metaEntry = artifactHolder.resolve(META_ENTRY_FILE_NAME);
        if (Files.notExists(metaEntry) || Files.isDirectory(metaEntry)) {
            throw new FileTransferServiceHelperUtilException("Can't locate " + META_ENTRY_FILE_NAME);
        }

        if (!Files.isReadable(metaEntry)) {
            throw new FileTransferServiceHelperUtilException("Unreadable " + META_ENTRY_FILE_NAME);
        }
        return metaEntry;
    }

    public static void writeChunk(ChunkDescriptor chunkDescriptor) throws FileTransferServiceHelperUtilException {
        if (chunkDescriptor == null) {
            throw new FileTransferServiceHelperUtilException("Received null for chuck descriptor");
        }
        FileDescriptor fileDescriptor = chunkDescriptor.getAssociateFileDescriptor();
        if (fileDescriptor == null) {
            throw new FileTransferServiceHelperUtilException("Target file descriptor is missing for retrieved chunk");
        }
        Path artifact = Paths.get(fileDescriptor.getAbsolutePath());
        try {
            InputStream chuckStream = chunkDescriptor.getChunk();
            byte []chunk = new byte[chuckStream.available()];
            chuckStream.read(chunk);
            Files.write(artifact, chunk, StandardOpenOption.CREATE, StandardOpenOption.SYNC, StandardOpenOption.APPEND);
        } catch (IOException e) {
            String msg = "Error encountered while writing to the " + artifact;
            log.error(msg, e);
            throw new FileTransferServiceHelperUtilException(msg, e);
        }
    }

    public static FileDescriptor resolve(URL downloadUrl) throws FileTransferServiceHelperUtilException {
        if (downloadUrl == null) {
            throw new FileTransferServiceHelperUtilException("Received null for download url");
        }

        if (!Objects.equals(System.getProperty("iot.gateway.host"), downloadUrl.getHost()) &&
                !Objects.equals(System.getProperty("iot.core.host"), downloadUrl.getHost())) {
            if (log.isDebugEnabled()) {
                log.debug("Download URL " + downloadUrl + " contains not matching host");
            }
            return null;
        }

        String []urlPathSegments = downloadUrl.getPath().split("/");

        FileDescriptor fileDescriptorResolvedFromRelease = resolve(urlPathSegments);
        if (fileDescriptorResolvedFromRelease != null) {
            return fileDescriptorResolvedFromRelease;
        }

        String file = urlPathSegments[urlPathSegments.length - 1];
        String query = downloadUrl.getQuery();
        if (query != null && query.startsWith("fileName=")) {
            String[] queryParts = query.split("=", 2);
            if (queryParts.length > 1 && !queryParts[1].isEmpty()) {
                file = queryParts[1];
            }
        }

        if (urlPathSegments.length < 2) {
            if (log.isDebugEnabled()) {
                log.debug("URL patch segments contain less than 2 segments");
            }
            return null;
        }

        String artifactHolder = urlPathSegments[urlPathSegments.length - 2];
        try {
            FileDescriptor fileDescriptor = new FileDescriptor();
            populateFileDescriptor(artifactHolder, fileDescriptor);
            if (!Objects.equals(file, fileDescriptor.getFullQualifiedName())) {
                if (log.isDebugEnabled()) {
                    log.debug("File name not equal to the file exists in the local");
                }
                return null;
            }
            return fileDescriptor;
        } catch (NotFoundException e) {
            if (log.isDebugEnabled()) {
                log.debug("Local URL not found in the system");
            }
            return null;
        }
    }

    private static void setMinimumPermissions(Path path) throws FileTransferServiceHelperUtilException {
        File file = path.toFile();
        if (!file.setReadable(true, true)) {
            throw new FileTransferServiceHelperUtilException("Failed to set read permission for " + file.getAbsolutePath());
        }

        if (!file.setWritable(true, true)) {
            throw new FileTransferServiceHelperUtilException("Failed to set write permission for " + file.getAbsolutePath());
        }
    }

    private static void createMetaEntry(FileMetaEntry fileMetaEntry, Path artifactHolder, Integer publisherTenantId)
            throws FileTransferServiceHelperUtilException {
        try {
            Path metaEntry = artifactHolder.resolve(META_ENTRY_FILE_NAME);
            JsonObject metadata = gson.toJsonTree(fileMetaEntry).getAsJsonObject();
            if (publisherTenantId != null) {
                metadata.addProperty(PUBLISHER_TENANT_ID, publisherTenantId);
            }
            String fileMetaJsonContent = gson.toJson(metadata);
            Files.write(metaEntry, fileMetaJsonContent.getBytes(StandardCharsets.UTF_8),
                    StandardOpenOption.CREATE, StandardOpenOption.SYNC);
        } catch (IOException e) {
            throw new FileTransferServiceHelperUtilException("Error encountered while creating meta entry", e);
        }
    }

    private static void createArtifactFile(FileMetaEntry fileMetaEntry, Path artifactHolder) throws FileTransferServiceHelperUtilException {
        try {
            Path artifactFile = artifactHolder.resolve(fileMetaEntry.getFileName() + "." + fileMetaEntry.getExtension());
            fileMetaEntry.setAbsolutePath(artifactFile.toAbsolutePath().toString());
            Files.createFile(artifactFile);
            setMinimumPermissions(artifactFile);
        } catch (IOException e) {
            throw new FileTransferServiceHelperUtilException("Error encountered while creating artifact file", e);
        }
    }

    private static FileDescriptor resolve(String []urlSegments) throws FileTransferServiceHelperUtilException {
        // check the possibility of url is pointing to a file resides in  the default storage path
        if (urlSegments.length < 4) {
            if (log.isDebugEnabled()) {
                log.debug("URL path segments contain less than 4 segments");
            }
            return null;
        }

        int tenantId;
        try {
            tenantId = Integer.parseInt(urlSegments[urlSegments.length - 4]);
        } catch (NumberFormatException e) {
            if (log.isDebugEnabled()) {
                log.debug("URL isn't pointing to a file resides in  the default storage path");
            }
            return null;
        }

        String fileName = urlSegments[urlSegments.length - 1];
        String folderName = urlSegments[urlSegments.length - 2];
        String appHash = urlSegments[urlSegments.length - 3];

        try {
            InputStream fileStream = DataHolder.getInstance().
                    getApplicationStorageManager().getFileStream(appHash, folderName, fileName, tenantId);
            if (fileStream == null) {
                if (log.isDebugEnabled()) {
                    log.debug("Could not found the file " + fileName);
                }
                return null;
            }

            String []fileNameSegments = fileName.split("\\.(?=[^.]+$)");
            if (fileNameSegments.length < 2) {
                throw new FileTransferServiceHelperUtilException("Invalid full qualified name encountered :" + fileName);
            }
            FileDescriptor fileDescriptor = new FileDescriptor();
            fileDescriptor.setFile(fileStream);
            fileDescriptor.setFullQualifiedName(fileName);
            fileDescriptor.setExtension(fileNameSegments[fileNameSegments.length - 1]);
            fileDescriptor.setFileName(fileNameSegments[fileNameSegments.length - 2]);
            fileDescriptor.setAbsolutePath(DataHolder.getInstance().
                    getApplicationStorageManager().getAbsolutePathOfFile(appHash, folderName, fileName, tenantId));
            return fileDescriptor;
        } catch (ApplicationStorageManagementException e) {
            throw new FileTransferServiceHelperUtilException("Error encountered while getting file input stream", e);
        }
    }

    public static Path createCategoryIconArtifactHolder(FileMetaEntry fileMetaEntry)
            throws FileTransferServiceHelperUtilException {
        try {
            Path root = Paths.get(
                    System.getProperty(CARBON_HOME),
                    "repository", "resources", CATEGORY_ICON_ROOT
            );
            if (Files.notExists(root)) {
                setMinimumPermissions(Files.createDirectories(root));
            }
            Path artifactHolder = root.resolve(UUID.randomUUID().toString());
            if (Files.exists(artifactHolder)) {
                throw new FileTransferServiceHelperUtilException(
                        "Artifact holder already exists in " + artifactHolder);
            }
            setMinimumPermissions(Files.createDirectory(artifactHolder));
            createMetaEntry(fileMetaEntry, artifactHolder, null);
            createArtifactFile(fileMetaEntry, artifactHolder);
            return artifactHolder;
        } catch (IOException e) {
            String msg = "Error occurred while creating category icon artifact holder";
            log.error(msg, e);
            throw new FileTransferServiceHelperUtilException(msg, e);
        }
    }


    public static void populateCategoryIconChunkDescriptor(
            String artifactHolder,
            InputStream chunk,
            ChunkDescriptor chunkDescriptor)
            throws FileTransferServiceHelperUtilException, NotFoundException {

        Path root = Paths.get(
                System.getProperty(CARBON_HOME),
                "repository", "resources", CATEGORY_ICON_ROOT
        );
        Path holder = root.resolve(artifactHolder);

        if (Files.notExists(holder)) {
            throw new NotFoundException(
                    holder.toAbsolutePath() + " does not exist");
        }
        if (!Files.isDirectory(holder)) {
            throw new FileTransferServiceHelperUtilException(
                    holder.toAbsolutePath() + " is not a directory");
        }

        Path metaEntry = locateMetaEntry(holder);
        chunkDescriptor.setChunk(chunk);
        FileDescriptor fileDescriptor = new FileDescriptor();
        populateFileDescriptor(metaEntry, holder, fileDescriptor);
        chunkDescriptor.setAssociateFileDescriptor(fileDescriptor);
    }
}
