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

package io.entgra.device.mgt.core.certificate.mgt.cert.admin.api.impl;

import io.entgra.device.mgt.core.apimgt.annotations.Scope;
import io.entgra.device.mgt.core.apimgt.annotations.Scopes;
import io.entgra.device.mgt.core.certificate.mgt.cert.admin.api.CertificateManagementAdminService;
import io.entgra.device.mgt.core.certificate.mgt.cert.admin.api.InputValidationException;
import io.entgra.device.mgt.core.certificate.mgt.cert.admin.api.beans.CertificateValidationRequest;
import io.entgra.device.mgt.core.certificate.mgt.cert.admin.api.beans.EnrollmentCertificate;
import io.entgra.device.mgt.core.certificate.mgt.cert.admin.api.beans.ErrorResponse;
import io.entgra.device.mgt.core.certificate.mgt.cert.admin.api.common.GsonMessageBodyHandler;
import io.entgra.device.mgt.core.certificate.mgt.cert.admin.api.util.CertificateMgtAPIUtils;
import io.entgra.device.mgt.core.certificate.mgt.core.dto.CertificateResponse;
import io.entgra.device.mgt.core.certificate.mgt.core.dto.CertificateValidationResult;
import io.entgra.device.mgt.core.certificate.mgt.core.exception.CertificateManagementException;
import io.entgra.device.mgt.core.certificate.mgt.core.exception.KeystoreException;
import io.entgra.device.mgt.core.certificate.mgt.core.service.CertificateManagementService;
import org.mockito.Mockito;
import org.powermock.api.mockito.PowerMockito;
import org.powermock.core.classloader.annotations.PowerMockIgnore;
import org.powermock.core.classloader.annotations.PrepareForTest;
import org.powermock.core.classloader.annotations.SuppressStaticInitializationFor;
import org.testng.Assert;
import org.testng.IObjectFactory;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.ObjectFactory;
import org.testng.annotations.Test;

import javax.ws.rs.GET;
import javax.ws.rs.POST;
import javax.ws.rs.Path;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Response;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.security.cert.X509Certificate;
import java.util.Arrays;

/**
 * Unit tests for the certificate validation operation of {@link CertificateManagementAdminServiceImpl}
 * (ticket 21215, CV-AC-001 to CV-AC-012). The core certificate management service is mocked.
 */
@PowerMockIgnore({"javax.ws.rs.*", "org.apache.log4j.*", "org.mockito.*", "javax.management.*"})
@SuppressStaticInitializationFor({"io.entgra.device.mgt.core.certificate.mgt.cert.admin.api.util.CertificateMgtAPIUtils"})
@PrepareForTest({CertificateMgtAPIUtils.class})
public class CertificateValidationAdminServiceImplTest {

    private static final String PEM = "dGVzdC1jZXJ0aWZpY2F0ZQ==";

    private CertificateManagementService certificateManagementService;
    private X509Certificate certificate;
    private CertificateManagementAdminServiceImpl adminService;

    @ObjectFactory
    public IObjectFactory getObjectFactory() {
        return new org.powermock.modules.testng.PowerMockObjectFactory();
    }

    @BeforeMethod
    public void setup() {
        certificateManagementService = Mockito.mock(CertificateManagementService.class);
        certificate = Mockito.mock(X509Certificate.class);
        PowerMockito.stub(PowerMockito.method(CertificateMgtAPIUtils.class, "getCertificateManagementService"))
                .toReturn(certificateManagementService);
        adminService = new CertificateManagementAdminServiceImpl();
    }

    private static CertificateValidationRequest request(String pem) {
        CertificateValidationRequest request = new CertificateValidationRequest();
        request.setPem(pem);
        return request;
    }

    private static String toJson(Object entity) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        new GsonMessageBodyHandler().writeTo(entity, entity.getClass(), entity.getClass(), null,
                MediaType.APPLICATION_JSON_TYPE, null, out);
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    private void givenResult(CertificateValidationResult result) throws Exception {
        Mockito.doReturn(certificate).when(certificateManagementService).pemToX509Certificate(PEM);
        Mockito.doReturn(result).when(certificateManagementService).validateCertificate(certificate);
    }

    @Test(description = "CV-AC-001: a registered, current certificate returns 200 with tenant id, tenant domain "
            + "and username")
    public void testValidCertificate() throws Exception {
        givenResult(CertificateValidationResult.valid(-1234, "carbon.super", "admin"));
        Response response = adminService.validateCertificate(request(PEM));
        Assert.assertEquals(response.getStatus(), Response.Status.OK.getStatusCode());
        Assert.assertEquals(toJson(response.getEntity()),
                "{\"valid\":true,\"tenantId\":-1234,\"tenantDomain\":\"carbon.super\",\"username\":\"admin\"}");
    }

    @Test(description = "CV-AC-003: a certificate owned by another tenant returns that tenant's id and domain")
    public void testOtherTenantCertificate() throws Exception {
        givenResult(CertificateValidationResult.valid(5, "tenant5.com", "tenant5user"));
        Response response = adminService.validateCertificate(request(PEM));
        Assert.assertEquals(response.getStatus(), Response.Status.OK.getStatusCode());
        Assert.assertEquals(toJson(response.getEntity()),
                "{\"valid\":true,\"tenantId\":5,\"tenantDomain\":\"tenant5.com\",\"username\":\"tenant5user\"}");
    }

    @Test(description = "CV-AC-004, CV-AC-005, CV-AC-006, CV-AC-007, CV-AC-012: invalid results return 200 with the "
            + "reason only, without tenant id, tenant domain or username")
    public void testInvalidResults() throws Exception {
        for (CertificateValidationResult.Reason reason : CertificateValidationResult.Reason.values()) {
            givenResult(CertificateValidationResult.invalid(reason));
            Response response = adminService.validateCertificate(request(PEM));
            Assert.assertEquals(response.getStatus(), Response.Status.OK.getStatusCode(), reason.name());
            Assert.assertEquals(toJson(response.getEntity()), "{\"valid\":false,\"reason\":\"" + reason.name() + "\"}");
        }
    }

    private static void assertBadRequest(Runnable call, String message) {
        try {
            call.run();
            Assert.fail("Expected a 400 InputValidationException");
        } catch (InputValidationException e) {
            Assert.assertEquals(e.getResponse().getStatus(), Response.Status.BAD_REQUEST.getStatusCode());
            Assert.assertEquals(((ErrorResponse) e.getResponse().getEntity()).getMessage(), message);
        }
    }

    @Test(description = "CV-AC-008: a missing body or an empty PEM returns 400 without calling the service")
    public void testMissingOrEmptyPem() throws Exception {
        String message = "Certificate PEM cannot be null or empty";
        assertBadRequest(() -> adminService.validateCertificate(null), message);
        assertBadRequest(() -> adminService.validateCertificate(request(null)), message);
        assertBadRequest(() -> adminService.validateCertificate(request("")), message);
        assertBadRequest(() -> adminService.validateCertificate(request("   ")), message);
        Mockito.verify(certificateManagementService, Mockito.never()).validateCertificate(Mockito.any());
    }

    @Test(description = "CV-AC-008: a PEM that is not a certificate returns 400 'Invalid certificate.'")
    public void testUnparsablePem() throws Exception {
        Mockito.doThrow(new KeystoreException("not a certificate")).when(certificateManagementService)
                .pemToX509Certificate(PEM);
        Response response = adminService.validateCertificate(request(PEM));
        Assert.assertEquals(response.getStatus(), Response.Status.BAD_REQUEST.getStatusCode());
        Assert.assertEquals(((ErrorResponse) response.getEntity()).getMessage(), "Invalid certificate.");

        Mockito.doReturn(null).when(certificateManagementService).pemToX509Certificate(PEM);
        response = adminService.validateCertificate(request(PEM));
        Assert.assertEquals(response.getStatus(), Response.Status.BAD_REQUEST.getStatusCode());
        Assert.assertEquals(((ErrorResponse) response.getEntity()).getMessage(), "Invalid certificate.");
        Mockito.verify(certificateManagementService, Mockito.never()).validateCertificate(Mockito.any());
    }

    @Test(description = "CV-FR-006: a database failure returns 500")
    public void testServiceFailure() throws Exception {
        Mockito.doReturn(certificate).when(certificateManagementService).pemToX509Certificate(PEM);
        Mockito.doThrow(new CertificateManagementException("db down")).when(certificateManagementService)
                .validateCertificate(certificate);
        Response response = adminService.validateCertificate(request(PEM));
        Assert.assertEquals(response.getStatus(), Response.Status.INTERNAL_SERVER_ERROR.getStatusCode());
        Assert.assertEquals(((ErrorResponse) response.getEntity()).getMessage(),
                "Error occurred while validating the certificate.");
    }

    @Test(description = "CV-AC-011: an unresolvable tenant domain (service exception) returns 500 and no valid body")
    public void testTenantDomainNotResolvable() throws Exception {
        Mockito.doReturn(certificate).when(certificateManagementService).pemToX509Certificate(PEM);
        Mockito.doThrow(new CertificateManagementException("No tenant domain is registered for tenant 5"))
                .when(certificateManagementService).validateCertificate(certificate);
        Response response = adminService.validateCertificate(request(PEM));
        Assert.assertEquals(response.getStatus(), Response.Status.INTERNAL_SERVER_ERROR.getStatusCode());
        Assert.assertTrue(response.getEntity() instanceof ErrorResponse);
        Assert.assertEquals(((ErrorResponse) response.getEntity()).getMessage(),
                "Error occurred while validating the certificate.");
        Assert.assertFalse(toJson(response.getEntity()).contains("\"valid\""));
    }

    @Test(description = "CV-FR-001: POST /validate is declared and does not clash with GET /{serialNumber}")
    public void testResourceDeclaration() throws Exception {
        Method validate = CertificateManagementAdminService.class.getMethod("validateCertificate",
                CertificateValidationRequest.class);
        Assert.assertNotNull(validate.getAnnotation(POST.class));
        Assert.assertEquals(validate.getAnnotation(Path.class).value(), "/validate");
        Method get = CertificateManagementAdminService.class.getMethod("getCertificate", String.class, String.class);
        Assert.assertNotNull(get.getAnnotation(GET.class));
        Assert.assertNull(get.getAnnotation(POST.class));
    }

    @Test(description = "CR-02, CR-03: the dm:certificate:validate scope is bound to the dedicated validate permission "
            + "and, by default, to the device management admin role only (not Internal/devicemgt-user)")
    public void testValidateScopePermission() {
        Scopes scopes = CertificateManagementAdminService.class.getAnnotation(Scopes.class);
        Assert.assertNotNull(scopes);
        Scope validateScope = null;
        for (Scope scope : scopes.scopes()) {
            if ("dm:certificate:validate".equals(scope.key())) {
                validateScope = scope;
            }
        }
        Assert.assertNotNull(validateScope, "Scope dm:certificate:validate is not declared");
        Assert.assertEquals(validateScope.permissions(), new String[]{"/device-mgt/admin/certificates/validate"});
        Assert.assertEquals(validateScope.roles(), new String[]{"Internal/devicemgt-admin"});
        Assert.assertFalse(Arrays.asList(validateScope.roles()).contains("Internal/devicemgt-user"));
    }

    @Test(description = "CV-AC-010: verify/{type} keeps its responses and does not use the validation operation")
    public void testVerifyAndroidUnchanged() throws Exception {
        EnrollmentCertificate enrollmentCertificate = new EnrollmentCertificate();
        enrollmentCertificate.setSerial("124380353155528759302");
        enrollmentCertificate.setPem(PEM);
        Mockito.doReturn(certificate).when(certificateManagementService).pemToX509Certificate(PEM);

        CertificateResponse verified = new CertificateResponse();
        verified.setCommonName("device-1");
        Mockito.doReturn(verified).when(certificateManagementService).verifyPEMSignature(certificate);
        Response response = adminService.verifyCertificate("android", enrollmentCertificate);
        Assert.assertEquals(response.getStatus(), Response.Status.OK.getStatusCode());
        Assert.assertEquals(response.getEntity(), "valid");

        Mockito.doReturn(null).when(certificateManagementService).verifyPEMSignature(certificate);
        response = adminService.verifyCertificate("android", enrollmentCertificate);
        Assert.assertEquals(response.getStatus(), Response.Status.OK.getStatusCode());
        Assert.assertEquals(response.getEntity(), "invalid");

        response = adminService.verifyCertificate("windows", enrollmentCertificate);
        Assert.assertEquals(response.getStatus(), Response.Status.OK.getStatusCode());
        Assert.assertEquals(response.getEntity(), "invalid");

        Mockito.verify(certificateManagementService, Mockito.never()).validateCertificate(Mockito.any());
    }
}
