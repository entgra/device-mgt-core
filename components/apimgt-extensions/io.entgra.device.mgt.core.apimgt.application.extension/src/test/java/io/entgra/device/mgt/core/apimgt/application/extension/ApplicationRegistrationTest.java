/*
 * Copyright (c) 2018 - 2026, Entgra (Pvt) Ltd. (http://www.entgra.io) All Rights Reserved.
 *
 * Entgra (Pvt) Ltd. licenses this file to you under the Apache License,
 * Version 2.0 (the "License"); you may not use this file except
 * in compliance with the License. You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either
 * express or implied. See the License for the specific language governing
 * permissions and limitations under the License.
 */

package io.entgra.device.mgt.core.apimgt.application.extension;

import io.entgra.device.mgt.core.apimgt.application.extension.bean.ApiApplicationProfile;
import io.entgra.device.mgt.core.apimgt.application.extension.exception.APIManagerException;
import io.entgra.device.mgt.core.apimgt.application.extension.internal.APIApplicationManagerExtensionDataHolder;
import io.entgra.device.mgt.core.apimgt.extension.rest.api.ConsumerRESTAPIServices;
import io.entgra.device.mgt.core.apimgt.extension.rest.api.ConsumerRESTAPIServicesImpl;
import io.entgra.device.mgt.core.apimgt.extension.rest.api.IOAuthClientService;
import io.entgra.device.mgt.core.apimgt.extension.rest.api.bean.APIMConsumer.IDNApplicationKeys;
import io.entgra.device.mgt.core.apimgt.extension.rest.api.bean.OAuthClientResponse;
import io.entgra.device.mgt.core.apimgt.extension.rest.api.constants.Constants;
import io.entgra.device.mgt.core.apimgt.extension.rest.api.exceptions.OAuthClientException;
import io.entgra.device.mgt.core.apimgt.extension.rest.api.internal.APIManagerServiceDataHolder;
import okhttp3.Request;
import okio.Buffer;
import org.json.JSONArray;
import org.json.JSONObject;
import org.testng.annotations.AfterClass;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.wso2.carbon.apimgt.impl.APIManagerConfiguration;
import org.wso2.carbon.apimgt.impl.APIManagerConfigurationService;
import org.wso2.carbon.apimgt.impl.APIManagerConfigurationServiceImpl;
import org.wso2.carbon.apimgt.impl.internal.ServiceReferenceHolder;
import org.wso2.carbon.context.PrivilegedCarbonContext;
import org.wso2.carbon.utils.multitenancy.MultitenantConstants;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

public class ApplicationRegistrationTest {
    private static final String APP_NAME = "entgra";
    private static final String SERVICE_USER = Constants.IDN_REST_API_INVOKER_USER;
    private static final String EXACT_ID = "exact-id";
    private static final String CREATED_ID = "created-id";
    private static final String GRANT_TYPE = "client_credentials";
    private static final String KEY_BODY =
            "{\"consumerKey\":\"fixture-key\",\"supportedGrantTypes\":[\"client_credentials\"]}";
    private static final String EMPTY_LIST = "{\"list\":[]}";
    private static final String APIM_HOST = "iot.apim.host";
    private static final String APIM_PORT = "iot.apim.https.port";
    private static final String CARBON_HOME = "carbon.home";
    private final Deque<ExpectedRequest> requests = new ArrayDeque<>();
    private APIManagementProviderService provider;
    private APIManagerConfigurationService previousConfig;
    private ConsumerRESTAPIServices previousConsumer;
    private String previousHost;
    private String previousPort;
    private String previousCarbonHome;

    @BeforeClass
    public void installServices() {
        previousHost = System.setProperty(APIM_HOST, "localhost");
        previousPort = System.setProperty(APIM_PORT, "9443");
        previousCarbonHome = System.getProperty(CARBON_HOME);
        if (previousCarbonHome == null) {
            System.setProperty(CARBON_HOME, System.getProperty("user.dir"));
        }
        ServiceReferenceHolder configHolder = ServiceReferenceHolder.getInstance();
        previousConfig = configHolder.getAPIManagerConfigurationService();
        configHolder.setAPIManagerConfigurationService(
                new APIManagerConfigurationServiceImpl(new APIManagerConfiguration()));
        APIManagerServiceDataHolder restHolder = APIManagerServiceDataHolder.getInstance();
        restHolder.setIoAuthClientService(new StubOAuthClient());
        APIApplicationManagerExtensionDataHolder providerHolder =
                APIApplicationManagerExtensionDataHolder.getInstance();
        previousConsumer = providerHolder.getConsumerRESTAPIServices();
        providerHolder.setConsumerRESTAPIServices(new ConsumerRESTAPIServicesImpl());
        provider = new APIManagementProviderServiceImpl();
    }

    @AfterClass(alwaysRun = true)
    public void restoreServices() {
        restoreProperty(APIM_HOST, previousHost);
        restoreProperty(APIM_PORT, previousPort);
        restoreProperty(CARBON_HOME, previousCarbonHome);
        ServiceReferenceHolder.getInstance().setAPIManagerConfigurationService(previousConfig);
        APIManagerServiceDataHolder.getInstance().setIoAuthClientService(null);
        APIApplicationManagerExtensionDataHolder.getInstance().setConsumerRESTAPIServices(previousConsumer);
    }

    @BeforeMethod
    public void startTenantFlow() {
        requests.clear();
        PrivilegedCarbonContext.startTenantFlow();
        PrivilegedCarbonContext.getThreadLocalCarbonContext()
                .setTenantDomain(MultitenantConstants.SUPER_TENANT_DOMAIN_NAME, true);
    }

    @AfterMethod(alwaysRun = true)
    public void endTenantFlow() {
        PrivilegedCarbonContext.endTenantFlow();
    }

    @DataProvider
    public Object[][] noExactMatches() {
        JSONObject partial = application("partial-id", "entgra-test");
        return new Object[][]{
                {new JSONArray()},
                {new JSONArray().put(partial)},
                {new JSONArray().put(application("shared-id", APP_NAME, "another-user"))},
                {new JSONArray().put(application("shared-case-id", "ENTGRA", "another-user"))},
                {new JSONArray().put(application("other-tenant-id", APP_NAME, SERVICE_USER + "@other.example"))},
                {new JSONArray().put(new JSONObject().put("applicationId", "missing-owner-id").put("name", APP_NAME))}
        };
    }

    @Test(dataProvider = "noExactMatches", description = "21589-T01 / APIM-AC-01 / UT-01")
    public void createsApplicationWhenNoEligibleApplicationMatches(JSONArray results) throws Exception {
        expectPage(0, results);
        expect("POST", Constants.APPLICATIONS_API, application(CREATED_ID, APP_NAME).toString(), request -> {
            Buffer body = new Buffer();
            assertNotNull(request.body());
            request.body().writeTo(body);
            assertEquals(new JSONObject(body.readUtf8()).getString("name"), APP_NAME);
        });
        expect("POST", Constants.SUBSCRIPTION_API + "/multiple", "[]");
        expect("GET", Constants.KEY_MANAGERS_API, "{\"list\":[{\"name\":\"fixture-manager\"}]}");
        expect("POST", Constants.APPLICATIONS_API + "/" + CREATED_ID + "/generate-keys", KEY_BODY);
        assertEquals(provider.registerApiApplication(profile()).getClientId(), "fixture-key");
        assertTrue(requests.isEmpty());
    }

    @Test(description = "21589-T01 / APIM-AC-02 / UT-02")
    public void reusesTheServiceOwnedApplicationWhenOnlyNameCaseDiffers() throws Exception {
        expectPage(0, new JSONArray().put(application("shared-id", APP_NAME, "another-user"))
                .put(application(EXACT_ID, "ENTGRA")));
        expectReuse();
        assertEquals(provider.registerApiApplication(profile()).getClientId(), "fixture-key");
        assertTrue(requests.isEmpty());
    }

    @Test(description = "21589-T01 / APIM-AC-02 / UT-02")
    public void selectsOnlyTheExactNameAmongPartialMatches() throws Exception {
        expectPage(0, new JSONArray().put(application("partial-id", "a-entgra-test"))
                .put(application(EXACT_ID, APP_NAME)).put(application("login-id", "entgra-login")));
        expectReuse();
        assertEquals(provider.registerApiApplication(profile()).getClientId(), "fixture-key");
        assertTrue(requests.isEmpty());
    }

    @Test(description = "21589-T01 / APIM-AC-03 / UT-03")
    public void selectsTheServiceOwnedApplicationAmongExactNames() throws Exception {
        expectPage(0, new JSONArray().put(application("other-exact-id", APP_NAME, "another-user"))
                .put(application(EXACT_ID, APP_NAME, SERVICE_USER + "@" + MultitenantConstants.SUPER_TENANT_DOMAIN_NAME))
                .put(application("login-id", "entgra-login")));
        expectReuse();
        assertEquals(provider.registerApiApplication(profile()).getClientId(), "fixture-key");
        assertTrue(requests.isEmpty());
    }

    @Test(description = "21589-T01 / APIM-AC-03: reject mismatched grants before changing the selected application")
    public void rejectsIncompatibleGrantsBeforeChangingTheServiceOwnedApplication() {
        expectPage(0, new JSONArray().put(application("shared-id", APP_NAME, "another-user"))
                .put(application(EXACT_ID, APP_NAME)));
        expect("GET", Constants.SUBSCRIPTION_API, EMPTY_LIST,
                request -> assertEquals(request.url().queryParameter("applicationId"), EXACT_ID));
        expect("GET", Constants.APPLICATIONS_API + "/" + EXACT_ID + "/oauth-keys",
                "{\"list\":[{\"consumerKey\":\"fixture-key\",\"supportedGrantTypes\":[\"password\"]}]}");

        APIManagerException failure = expectThrows(APIManagerException.class,
                () -> provider.registerApiApplication(profile()));
        assertTrue(failure.getMessage().contains("OAuth grants are incompatible"));
        assertTrue(requests.isEmpty());
    }

    @Test(description = "21589-T01 / APIM-AC-04 / UT-04")
    public void selectsAnExactMatchOnTheNextPage() throws Exception {
        JSONArray firstPage = fullPageOfPartialMatches();
        firstPage.put(24, application("shared-id", APP_NAME, "another-user"));
        expectPage(0, firstPage);
        expectPage(25, new JSONArray().put(application(EXACT_ID, APP_NAME)));
        expectReuse();
        assertEquals(provider.registerApiApplication(profile()).getClientId(), "fixture-key");
        assertTrue(requests.isEmpty());
    }

    @Test(description = "21589-T01 / APIM-AC-04 / UT-04")
    public void stopsPagingWhenAFullPageContainsTheOwnedExactMatch() throws Exception {
        JSONArray firstPage = fullPageOfPartialMatches();
        firstPage.put(24, application(EXACT_ID, APP_NAME));
        expectPage(0, firstPage);
        expectReuse();
        assertEquals(provider.registerApiApplication(profile()).getClientId(), "fixture-key");
        assertTrue(requests.isEmpty());
    }

    @Test(description = "21589-T01 / APIM-AC-04 / UT-05")
    public void failsBeforeWritingWhenTheNextPageCannotBeRead() {
        expectPage(0, fullPageOfPartialMatches());
        expect("GET", Constants.APPLICATIONS_API, null, request -> {
            assertPage(request, 25);
            throw new OAuthClientException("Fixture could not read next page");
        });
        APIManagerException failure = expectThrows(APIManagerException.class,
                () -> provider.registerApiApplication(profile()));
        assertTrue(failure.getMessage().contains("Error encountered while creating API application"));
        assertTrue(requests.isEmpty());
    }

    private void expectReuse() {
        expect("GET", Constants.SUBSCRIPTION_API, EMPTY_LIST,
                request -> assertEquals(request.url().queryParameter("applicationId"), EXACT_ID));
        expect("GET", Constants.APPLICATIONS_API + "/" + EXACT_ID + "/oauth-keys",
                "{\"list\":[" + KEY_BODY + "]}");
    }

    private void expectPage(int offset, JSONArray results) {
        expect("GET", Constants.APPLICATIONS_API, new JSONObject().put("list", results).toString(),
                request -> assertPage(request, offset));
    }

    private static void assertPage(Request request, int offset) {
        assertEquals(request.url().queryParameter("query"), APP_NAME);
        String actualOffset = request.url().queryParameter("offset");
        String actualLimit = request.url().queryParameter("limit");
        assertEquals(actualOffset == null ? "0" : actualOffset, Integer.toString(offset));
        assertEquals(actualLimit == null ? "25" : actualLimit, "25");
    }

    private void expect(String method, String path, String responseBody) {
        expect(method, path, responseBody, request -> { });
    }

    private void expect(String method, String path, String responseBody, RequestCheck check) {
        requests.add(new ExpectedRequest(method, path, responseBody, check));
    }

    private static JSONArray fullPageOfPartialMatches() {
        JSONArray page = new JSONArray();
        for (int i = 0; i < 25; i++) {
            page.put(application("prefix-id-" + i, "a-entgra-" + i));
        }
        return page;
    }

    private static JSONObject application(String id, String name) {
        return application(id, name, SERVICE_USER);
    }

    private static JSONObject application(String id, String name, String owner) {
        return new JSONObject().put("applicationId", id).put("name", name).put("owner", owner);
    }

    private static ApiApplicationProfile profile() {
        ApiApplicationProfile profile = new ApiApplicationProfile();
        profile.setApplicationName(APP_NAME);
        profile.setTags(new String[0]);
        profile.setGrantTypes(GRANT_TYPE);
        return profile;
    }

    private static void restoreProperty(String name, String value) {
        if (value == null) {
            System.clearProperty(name);
        } else {
            System.setProperty(name, value);
        }
    }

    @FunctionalInterface
    private interface RequestCheck {
        void verify(Request request) throws IOException, OAuthClientException;
    }

    private static class ExpectedRequest {
        private final String method;
        private final String path;
        private final String responseBody;
        private final RequestCheck check;

        private ExpectedRequest(String method, String path, String responseBody, RequestCheck check) {
            this.method = method;
            this.path = path;
            this.responseBody = responseBody;
            this.check = check;
        }
    }

    private class StubOAuthClient implements IOAuthClientService {
        @Override
        public OAuthClientResponse execute(Request request) throws OAuthClientException {
            assertEquals(PrivilegedCarbonContext.getThreadLocalCarbonContext().getTenantDomain(),
                    MultitenantConstants.SUPER_TENANT_DOMAIN_NAME);
            ExpectedRequest expected = requests.poll();
            assertNotNull(expected, "Unexpected request: " + request.method() + " " + request.url());
            assertEquals(request.method(), expected.method);
            assertEquals(request.url().encodedPath(), expected.path);
            try {
                expected.check.verify(request);
            } catch (IOException e) {
                throw new AssertionError("Could not read fixture request", e);
            }
            return new OAuthClientResponse(200, expected.responseBody, true);
        }

        @Override
        public IDNApplicationKeys getIdnApplicationKeys(String clientName, String grantTypes) {
            throw new AssertionError("Unexpected IDN application registration");
        }
    }
}
