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
package io.entgra.device.mgt.core.certificate.mgt.core.service;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import io.entgra.device.mgt.core.certificate.mgt.core.util.CertificateManagementConstants;
import io.entgra.device.mgt.core.certificate.mgt.core.util.CertificateManagerUtil;
import io.entgra.device.mgt.core.device.mgt.common.CertificatePaginationRequest;
import io.entgra.device.mgt.core.certificate.mgt.core.dao.CertificateDAO;
import io.entgra.device.mgt.core.certificate.mgt.core.dao.CertificateManagementDAOException;
import io.entgra.device.mgt.core.certificate.mgt.core.dao.CertificateManagementDAOFactory;
import io.entgra.device.mgt.core.certificate.mgt.core.dto.CertificateResponse;
import io.entgra.device.mgt.core.certificate.mgt.core.dto.CertificateValidationResult;
import io.entgra.device.mgt.core.certificate.mgt.core.dto.SCEPResponse;
import io.entgra.device.mgt.core.certificate.mgt.core.exception.CertificateManagementException;
import io.entgra.device.mgt.core.certificate.mgt.core.exception.KeystoreException;
import io.entgra.device.mgt.core.certificate.mgt.core.exception.TransactionManagementException;
import io.entgra.device.mgt.core.certificate.mgt.core.impl.CertificateGenerator;
import io.entgra.device.mgt.core.certificate.mgt.core.impl.KeyStoreReader;
import io.entgra.device.mgt.core.certificate.mgt.core.internal.CertificateManagementDataHolder;
import io.entgra.device.mgt.core.certificate.mgt.core.util.Serializer;

import io.entgra.device.mgt.core.device.mgt.common.exceptions.MetadataManagementException;
import io.entgra.device.mgt.core.device.mgt.common.metadata.mgt.Metadata;
import org.apache.commons.lang.StringUtils;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.bouncycastle.pkcs.PKCS10CertificationRequest;
import org.wso2.carbon.user.api.UserStoreException;
import org.wso2.carbon.user.core.service.RealmService;


import java.io.IOException;
import java.io.InputStream;
import java.math.BigInteger;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.PrivateKey;
import java.security.cert.Certificate;
import java.security.cert.CertificateEncodingException;
import java.security.cert.X509Certificate;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Objects;

public class CertificateManagementServiceImpl implements CertificateManagementService {

    private static final Log log = LogFactory.getLog(CertificateManagementServiceImpl.class);
    private static CertificateManagementServiceImpl certificateManagementServiceImpl;
    private static KeyStoreReader keyStoreReader;
    private static CertificateGenerator certificateGenerator;

    private CertificateManagementServiceImpl() {
    }

    public static CertificateManagementServiceImpl getInstance() {
        if (certificateManagementServiceImpl == null) {
            certificateManagementServiceImpl = new CertificateManagementServiceImpl();
            keyStoreReader = new KeyStoreReader();
            certificateGenerator = new CertificateGenerator();
        }
        return certificateManagementServiceImpl;
    }

    public Certificate getCACertificate() throws KeystoreException {
        return keyStoreReader.getCACertificate();
    }

    public Certificate getRACertificate() throws KeystoreException {
        return keyStoreReader.getRACertificate();
    }

    public List<X509Certificate> getRootCertificates(byte[] ca, byte[] ra) throws KeystoreException {
        return certificateGenerator.getRootCertificates(ca, ra);
    }

    public X509Certificate generateX509Certificate() throws KeystoreException {
        return certificateGenerator.generateX509Certificate();
    }

    public SCEPResponse getCACertSCEP() throws KeystoreException {
        return certificateGenerator.getCACert();
    }

    public byte[] getCACapsSCEP() {
        return CertificateManagementConstants.POST_BODY_CA_CAPS.getBytes();
    }

    public byte[] getPKIMessageSCEP(InputStream inputStream) throws KeystoreException {
        return certificateGenerator.getPKIMessage(inputStream);
    }

    public X509Certificate generateCertificateFromCSR(PrivateKey privateKey,
                                                      PKCS10CertificationRequest request,
                                                      String issueSubject) throws KeystoreException {
        return certificateGenerator.generateCertificateFromCSR(privateKey, request, issueSubject);
    }

    public Certificate getCertificateByAlias(String alias) throws KeystoreException {
        return keyStoreReader.getCertificateByAlias(alias);
    }

    public boolean verifySignature(String headerSignature) throws KeystoreException {
        return certificateGenerator.verifySignature(headerSignature);
    }

    public CertificateResponse verifyPEMSignature(X509Certificate requestCertificate) throws KeystoreException {
        return certificateGenerator.verifyPEMSignature(requestCertificate);
    }

    @Override
    public CertificateResponse verifySubjectDN(String requestDN) throws KeystoreException {
        return certificateGenerator.verifyCertificateDN(requestDN);
    }

    public X509Certificate extractCertificateFromSignature(String headerSignature) throws KeystoreException {
        return certificateGenerator.extractCertificateFromSignature(headerSignature);
    }

    public String extractChallengeToken(X509Certificate certificate) {
        return certificateGenerator.extractChallengeToken(certificate);
    }

    public X509Certificate getSignedCertificateFromCSR(String binarySecurityToken) throws KeystoreException {
        return certificateGenerator.getSignedCertificateFromCSR(binarySecurityToken);
    }

    public CertificateResponse getCertificateBySerial(String serial) throws KeystoreException {
        return keyStoreReader.getCertificateBySerial(serial);
    }

    public void saveCertificate(List<io.entgra.device.mgt.core.certificate.mgt.core.bean.Certificate> certificate)
            throws KeystoreException {
        certificateGenerator.saveCertInKeyStore(certificate);
    }

    public X509Certificate pemToX509Certificate(String pem) throws KeystoreException {
        return certificateGenerator.pemToX509Certificate(pem);
    }

    public CertificateResponse retrieveCertificate(String serialNumber) throws CertificateManagementException {
        CertificateDAO certificateDAO;
        try {
            CertificateManagementDAOFactory.openConnection();
            certificateDAO = CertificateManagementDAOFactory.getCertificateDAO();
            return certificateDAO.retrieveCertificate(serialNumber);
        } catch (SQLException e) {
            String msg = "Error occurred while opening a connection to the underlying data source";
            throw new CertificateManagementException(msg, e);
        } catch (CertificateManagementDAOException e) {
            String msg = "Error occurred while looking up for the certificate carrying the serial number '" +
                    serialNumber + "' in the underlying certificate repository";
            throw new CertificateManagementException(msg, e);
        } finally {
            CertificateManagementDAOFactory.closeConnection();
        }
    }

    @Override
    public PaginationResult getAllCertificates(CertificatePaginationRequest request) throws CertificateManagementException {
        try {
            CertificateManagementDAOFactory.openConnection();
            CertificateDAO certificateDAO = CertificateManagementDAOFactory.getCertificateDAO();
            return certificateDAO.getAllCertificates(request);
        } catch (SQLException e) {
            String msg = "Error occurred while opening a connection to the underlying data source";
            log.error(msg, e);
            throw new CertificateManagementException(msg, e);
        } catch (CertificateManagementDAOException e) {
            String msg = "Error occurred while looking up for the list of certificates managed in the underlying " +
                    "certificate repository";
            log.error(msg, e);
            throw new CertificateManagementException(msg, e);
        } finally {
            CertificateManagementDAOFactory.closeConnection();
        }
    }
    @Override
    public boolean removeCertificate(String serialNumber) throws CertificateManagementException {
        try {
            CertificateManagementDAOFactory.beginTransaction();
            CertificateDAO certificateDAO = CertificateManagementDAOFactory.getCertificateDAO();
            boolean status = certificateDAO.removeCertificate(serialNumber);
            CertificateManagementDAOFactory.commitTransaction();
            return status;
        } catch (TransactionManagementException e) {
            String msg = "Error occurred while removing certificate carrying serialNumber '" + serialNumber + "'";
            log.error(msg, e);
            throw new CertificateManagementException(msg, e);
        } catch (CertificateManagementDAOException e) {
            CertificateManagementDAOFactory.rollbackTransaction();
            String msg = "Error occurred while removing the certificate carrying serialNumber '" + serialNumber +
                    "' from the certificate repository";
            log.error(msg, e);
            throw new CertificateManagementException(msg, e);
        }
    }

    @Override
    public boolean getValidateMetaValue() throws CertificateManagementException {
        Metadata metadata;
        try {
            metadata = CertificateManagerUtil.getMetadataManagementService().retrieveMetadata(CertificateManagementConstants.CERTIFICATE_DELETE);
            if (metadata != null) {
                String metaValue = metadata.getMetaValue();
                if (StringUtils.isNotEmpty(metaValue)) {
                    JsonParser parser = new JsonParser();
                    JsonObject jsonObject = parser.parse(metaValue).getAsJsonObject();
                    return jsonObject.get(CertificateManagementConstants.IS_CERTIFICATE_DELETE_ENABLE).getAsBoolean();
                }
            }
            return false;
        } catch (MetadataManagementException e) {
            String msg = "Error occurred while getting the metadata entry for metaKey: " + CertificateManagementConstants.CERTIFICATE_DELETE;
            log.error(msg, e);
            throw new CertificateManagementException(msg, e);
        } catch (JsonParseException e) {
            String msg = "Error occurred while parsing the JSON metadata value for metaKey: " + CertificateManagementConstants.CERTIFICATE_DELETE;
            log.error(msg, e);
            throw new CertificateManagementException(msg, e);
        }
    }

    @Override
    public List<CertificateResponse> getCertificates() throws CertificateManagementException {
        try {
            CertificateManagementDAOFactory.openConnection();
            CertificateDAO certificateDAO = CertificateManagementDAOFactory.getCertificateDAO();
            return certificateDAO.getAllCertificates();
        } catch (SQLException e) {
            String msg = "Error occurred while opening a connection to the underlying data source";
            log.error(msg, e);
            throw new CertificateManagementException(msg, e);
        } catch (CertificateManagementDAOException e) {
            String msg = "Error occurred while looking up for the list of certificates managed in the " +
                    "underlying certificate repository";
            log.error(msg, e);
            throw new CertificateManagementException(msg, e);
        } finally {
            CertificateManagementDAOFactory.closeConnection();
        }
    }

    @Override
    public List<CertificateResponse> searchCertificates(String serialNumber) throws CertificateManagementException {
        try {
            CertificateManagementDAOFactory.openConnection();
            CertificateDAO certificateDAO = CertificateManagementDAOFactory.getCertificateDAO();
            return certificateDAO.searchCertificate(serialNumber);
        } catch (SQLException e) {
            String msg = "Error occurred while opening a connection to the underlying data source";
            log.error(msg, e);
            throw new CertificateManagementException(msg, e);
        } catch (CertificateManagementDAOException e) {
            String msg = "Error occurred while searching for the list of certificates carrying the serial number '" +
                    serialNumber + "' in the underlying certificate repository";
            log.error(msg, e);
            throw new CertificateManagementException(msg, e);
        } finally {
            CertificateManagementDAOFactory.closeConnection();
        }
    }

    @Override
    public X509Certificate generateAlteredCertificateFromCSR(String csr) throws KeystoreException{
        return certificateGenerator.generateAlteredCertificateFromCSR(csr);
    }

    @Override
    public CertificateValidationResult validateCertificate(X509Certificate certificate)
            throws CertificateManagementException {
        if (certificate == null || certificate.getSerialNumber() == null) {
            throw new IllegalArgumentException("Certificate with a serial number is required for validation");
        }
        BigInteger serial = certificate.getSerialNumber();
        List<String> serials = new ArrayList<>();
        serials.add(serial.toString());
        String hexSerial = serial.toString(16);
        if (!hexSerial.equals(serial.toString())) {
            serials.add(hexSerial);
        }

        List<CertificateResponse> matches;
        try {
            CertificateManagementDAOFactory.openConnection();
            CertificateDAO certificateDAO = CertificateManagementDAOFactory.getCertificateDAO();
            matches = certificateDAO.findBySerialAcrossTenants(serials);
        } catch (SQLException e) {
            String msg = "Error occurred while opening a connection to the underlying data source";
            log.error(msg, e);
            throw new CertificateManagementException(msg, e);
        } catch (CertificateManagementDAOException e) {
            String msg = "Error occurred while looking up certificates by serial number across tenants";
            log.error(msg, e);
            throw new CertificateManagementException(msg, e);
        } finally {
            CertificateManagementDAOFactory.closeConnection();
        }

        matches = filterByFingerprint(matches, sha256Fingerprint(certificate));
        if (matches.isEmpty()) {
            return CertificateValidationResult.invalid(CertificateValidationResult.Reason.NOT_REGISTERED);
        }
        CertificateResponse owner = matches.get(0);
        for (CertificateResponse match : matches) {
            if (match.getTenantId() != owner.getTenantId()
                    || !Objects.equals(match.getUsername(), owner.getUsername())) {
                return CertificateValidationResult.invalid(CertificateValidationResult.Reason.AMBIGUOUS);
            }
        }
        Date notAfter = certificate.getNotAfter();
        if (notAfter == null || new Date().after(notAfter)) {
            return CertificateValidationResult.invalid(CertificateValidationResult.Reason.EXPIRED);
        }
        int tenantId = owner.getTenantId();
        return CertificateValidationResult.valid(tenantId, resolveTenantDomain(tenantId), owner.getUsername());
    }

    /**
     * Computes the SHA-256 fingerprint of a certificate over its DER encoding (ticket 21215, CV-FR-008).
     *
     * @param certificate certificate to fingerprint
     * @return the SHA-256 digest of the encoded certificate
     * @throws CertificateManagementException if the certificate cannot be encoded or SHA-256 is not available
     */
    private byte[] sha256Fingerprint(X509Certificate certificate) throws CertificateManagementException {
        try {
            return MessageDigest.getInstance("SHA-256").digest(certificate.getEncoded());
        } catch (CertificateEncodingException e) {
            String msg = "Error occurred while encoding the certificate with serial " + certificate.getSerialNumber()
                    + " to compute its fingerprint";
            log.error(msg, e);
            throw new CertificateManagementException(msg, e);
        } catch (NoSuchAlgorithmException e) {
            String msg = "SHA-256 is not available to compute the certificate fingerprint";
            log.error(msg, e);
            throw new CertificateManagementException(msg, e);
        }
    }

    /**
     * Keeps only the stored certificate entries whose certificate has the given SHA-256 fingerprint (ticket 21215,
     * CV-FR-008). Entries with no stored certificate, bytes that cannot be deserialized, or content that is not an
     * X.509 certificate are skipped and logged with their serial number and tenant id only.
     *
     * @param candidates  stored entries found by serial number
     * @param fingerprint SHA-256 fingerprint of the presented certificate
     * @return the entries whose stored certificate matches the presented one; empty when none match
     * @throws CertificateManagementException if SHA-256 is not available
     */
    private List<CertificateResponse> filterByFingerprint(List<CertificateResponse> candidates, byte[] fingerprint)
            throws CertificateManagementException {
        List<CertificateResponse> kept = new ArrayList<>();
        if (candidates == null) {
            return kept;
        }
        for (CertificateResponse candidate : candidates) {
            byte[] bytes = candidate.getCertificate();
            Object stored = null;
            if (bytes != null) {
                try {
                    stored = Serializer.deserialize(bytes);
                } catch (IOException | ClassNotFoundException e) {
                    stored = null;
                }
            }
            if (!(stored instanceof X509Certificate)) {
                log.warn("Skipping stored certificate with serial " + candidate.getSerialNumber() + " in tenant "
                        + candidate.getTenantId() + " during validation: no readable X.509 certificate is stored");
                continue;
            }
            byte[] storedFingerprint;
            try {
                storedFingerprint = MessageDigest.getInstance("SHA-256")
                        .digest(((X509Certificate) stored).getEncoded());
            } catch (CertificateEncodingException e) {
                log.warn("Skipping stored certificate with serial " + candidate.getSerialNumber() + " in tenant "
                        + candidate.getTenantId() + " during validation: the stored certificate cannot be encoded");
                continue;
            } catch (NoSuchAlgorithmException e) {
                String msg = "SHA-256 is not available to compute the certificate fingerprint";
                log.error(msg, e);
                throw new CertificateManagementException(msg, e);
            }
            if (MessageDigest.isEqual(fingerprint, storedFingerprint)) {
                kept.add(candidate);
            }
        }
        return kept;
    }

    /**
     * Resolves the tenant domain of a tenant id through the Carbon tenant manager. Used only for a valid validation
     * result; an unresolvable domain is a hard error (ticket 21215, CV-FR-007).
     *
     * @param tenantId tenant id of the matched certificate entry
     * @return the tenant domain, never null or empty
     * @throws CertificateManagementException if the realm service is unavailable, the lookup fails or no domain
     *                                        is registered for the tenant
     */
    private String resolveTenantDomain(int tenantId) throws CertificateManagementException {
        RealmService realmService = CertificateManagementDataHolder.getInstance().getRealmService();
        if (realmService == null) {
            String msg = "Realm service is not available to resolve the tenant domain of tenant " + tenantId;
            log.error(msg);
            throw new CertificateManagementException(msg);
        }
        String tenantDomain;
        try {
            tenantDomain = realmService.getTenantManager().getDomain(tenantId);
        } catch (UserStoreException e) {
            String msg = "Error occurred while resolving the tenant domain of tenant " + tenantId;
            log.error(msg, e);
            throw new CertificateManagementException(msg, e);
        }
        if (StringUtils.isEmpty(tenantDomain)) {
            String msg = "No tenant domain is registered for tenant " + tenantId;
            log.error(msg);
            throw new CertificateManagementException(msg);
        }
        return tenantDomain;
    }

}
