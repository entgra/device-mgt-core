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
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND,
 * either express or implied. See the License for the specific language
 * governing permissions and limitations under the License.
 */

package io.entgra.device.mgt.core.apimgt.extension.rest.api;

import io.entgra.device.mgt.core.apimgt.extension.rest.api.bean.APIMConsumer.Application;
import io.entgra.device.mgt.core.apimgt.extension.rest.api.constants.Constants;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okio.Buffer;
import org.json.JSONArray;
import org.json.JSONObject;
import org.testng.annotations.Test;
import org.wso2.carbon.context.PrivilegedCarbonContext;
import org.wso2.carbon.user.api.UserRealm;
import org.wso2.carbon.user.api.UserStoreManager;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;

public class TenantApplicationPaginationTest {
    private static final String TENANT = "pagination.example";
    private static final String SERVICE_USER = Constants.IDN_REST_API_INVOKER_USER;
    private static final String TENANT_SERVICE_USER = SERVICE_USER + "@" + TENANT;
    private static final String BASE_URL = "https://apim.example";
    private static final String APP_NAME = "entgra";
    private static final String APP_ID = "tenant-app-id";
    private static final String ACCESS_TOKEN = "tenant-fixture-token";
    private static final MediaType JSON = MediaType.parse("application/json");

    @Test(description = "21589-T01 / APIM-AC-04 / UT-04: authenticate both pages in a non-super tenant")
    public void authenticatesBothPagesAsTheNonSuperTenantServiceUser() throws Exception {
        List<String> calls = new ArrayList<>();
        List<String> offsets = new ArrayList<>();
        OkHttpClient transport = new OkHttpClient.Builder()
                .addInterceptor(chain -> respond(chain.request(), calls, offsets))
                .build();
        OAuthClient oauthClient = new OAuthClient(transport, BASE_URL + "/token", BASE_URL + "/dcr");
        ConsumerRESTAPIServices applications = new ConsumerRESTAPIServicesImpl(oauthClient, BASE_URL);

        String previousCarbonHome = System.getProperty("carbon.home");
        if (previousCarbonHome == null) {
            System.setProperty("carbon.home", System.getProperty("user.dir"));
        }
        PrivilegedCarbonContext.startTenantFlow();
        try {
            PrivilegedCarbonContext context = PrivilegedCarbonContext.getThreadLocalCarbonContext();
            context.setTenantDomain(TENANT, false);
            context.setTenantId(42, false);
            UserRealm realm = mock(UserRealm.class);
            UserStoreManager userStore = mock(UserStoreManager.class);
            when(realm.getUserStoreManager()).thenReturn(userStore);
            when(userStore.isExistingUser(SERVICE_USER)).thenReturn(true);
            context.setUserRealm(realm);

            Application application = applications.findOwnedApplicationByExactName(APP_NAME).orElseThrow();
            assertEquals(application.getApplicationId(), APP_ID);
            assertEquals(calls, List.of("/dcr", "/token", Constants.APPLICATIONS_API, Constants.APPLICATIONS_API));
            assertEquals(offsets, List.of("0", "25"));
        } finally {
            PrivilegedCarbonContext.endTenantFlow();
            if (previousCarbonHome == null) {
                System.clearProperty("carbon.home");
            }
        }
    }

    private static Response respond(Request request, List<String> calls, List<String> offsets) throws IOException {
        String path = request.url().encodedPath();
        calls.add(path);
        String responseBody;
        switch (path) {
            case "/dcr":
                assertEquals(request.method(), "POST");
                assertEquals(readBody(request).getString("owner"), TENANT_SERVICE_USER);
                responseBody = "{\"clientId\":\"fixture-client\",\"clientSecret\":\"fixture-secret\"}";
                break;
            case "/token":
                assertEquals(request.method(), "POST");
                assertEquals(readBody(request).getString("username"), TENANT_SERVICE_USER);
                responseBody = new JSONObject().put("access_token", ACCESS_TOKEN)
                        .put("refresh_token", "fixture-refresh-token").toString();
                break;
            case Constants.APPLICATIONS_API:
                assertEquals(request.method(), "GET");
                assertEquals(request.header(Constants.AUTHORIZATION_HEADER_NAME), "Bearer " + ACCESS_TOKEN);
                assertEquals(request.url().queryParameter("query"), APP_NAME);
                assertEquals(request.url().queryParameter("limit"), "25");
                String offset = request.url().queryParameter("offset");
                offsets.add(offset);
                responseBody = applicationPage(offset).toString();
                break;
            default:
                throw new AssertionError("Unexpected fixture request path: " + path);
        }
        return new Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").body(ResponseBody.create(responseBody, JSON)).build();
    }

    private static JSONObject readBody(Request request) throws IOException {
        assertNotNull(request.body());
        Buffer buffer = new Buffer();
        request.body().writeTo(buffer);
        return new JSONObject(buffer.readUtf8());
    }

    private static JSONObject applicationPage(String offset) {
        JSONArray applications = new JSONArray();
        if ("0".equals(offset)) {
            for (int i = 0; i < 25; i++) {
                applications.put(new JSONObject().put("name", "a-entgra-" + i)
                        .put("applicationId", "partial-" + i).put("owner", TENANT_SERVICE_USER));
            }
        } else {
            assertEquals(offset, "25");
            applications.put(new JSONObject().put("name", "ENTGRA")
                    .put("applicationId", APP_ID).put("owner", TENANT_SERVICE_USER));
        }
        return new JSONObject().put("list", applications);
    }
}
