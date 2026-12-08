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

package io.entgra.device.mgt.core.certificate.mgt.core.dao;

import io.entgra.device.mgt.core.device.mgt.common.CertificatePaginationRequest;
import io.entgra.device.mgt.core.certificate.mgt.core.bean.Certificate;
import io.entgra.device.mgt.core.certificate.mgt.core.dto.CertificateResponse;
import io.entgra.device.mgt.core.certificate.mgt.core.exception.CertificateManagementException;
import io.entgra.device.mgt.core.certificate.mgt.core.service.PaginationResult;

import java.util.List;

/**
 * This class represents the key operations associated with persisting certificate related
 * information.
 */
public interface CertificateDAO {

    /**
     * This can be used to store a certificate in the database, where it will be stored against the serial number
     * of the certificate.
     *
     * @param certificate Holds the certificate and relevant details.
     * @throws CertificateManagementDAOException
     *
     */
    void addCertificate(List<Certificate> certificate)
            throws CertificateManagementDAOException;

    /**
     * This can be used to store a certificate in the database, where it will be stored against the serial number
     * of the certificate.
     *
     * @param certificate Holds the certificate and relevant details.
     * @throws CertificateManagementDAOException
     *
     */
    void addCertificate(Certificate certificate)
            throws CertificateManagementDAOException;

    /**
     * Usage is to obtain a certificate stored in the database by providing the common name.
     *
     * @param serialNumber Serial number of the certificate.
     * @return representation of the certificate.
     * @throws CertificateManagementDAOException
     *
     */
    CertificateResponse retrieveCertificate(String serialNumber) throws CertificateManagementDAOException;

    /**
     * Obtain a certificated stored in the database by providing the common name and the tenant ID
     *
     * @param serialNumber Serial number (Common name) of the certificate
     * @param tenantId ID of the certificate owning tenant
     * @return representation of the certificate.
     * @throws CertificateManagementDAOException if fails to read the certificate from the database
     */
    CertificateResponse retrieveCertificate(String serialNumber, int tenantId) throws CertificateManagementDAOException;

    /**
     * Get all the certificates in a paginated manner.
     *
     * @param request index of the paginated result.
     * @return Pagination result with data and the count of results.
     * @throws CertificateManagementDAOException
     *
     */
    PaginationResult getAllCertificates(CertificatePaginationRequest request) throws CertificateManagementDAOException;

    /**
     * Get all the certificates.
     *
     * @return List of certificates
     * @throws CertificateManagementDAOException
     *
     */
    List<CertificateResponse> getAllCertificates() throws CertificateManagementDAOException;

    /**
     * Delete a certificate identified by a serial number()
     *
     * @param serialNumber number
     * @return whether the certificate was removed or not.
     */
    boolean removeCertificate(String serialNumber) throws CertificateManagementDAOException;

    List<CertificateResponse> searchCertificate(String serialNumber) throws CertificateManagementDAOException;

    /**
     * Find stored certificate entries whose serial number exactly matches one of the given values, in any tenant.
     * The comparison is case-insensitive so that hexadecimal serials match regardless of letter case. Unlike the
     * other read operations, this lookup is not limited to the tenant of the caller.
     *
     * @param serials serial number values to look for (for example the decimal and hexadecimal forms of a serial).
     * @return matching entries carrying the stored serial number, tenant id, username and serialized certificate
     *         bytes (not deserialized); empty when none match.
     * @throws CertificateManagementDAOException if the lookup fails.
     */
    List<CertificateResponse> findBySerialAcrossTenants(List<String> serials) throws CertificateManagementDAOException;

}
