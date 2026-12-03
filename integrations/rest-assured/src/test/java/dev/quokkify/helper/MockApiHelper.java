package dev.quokkify.helper;

import dev.quokkify.model.CatFactPojo;
import dev.quokkify.model.ReqresUserPojo;
import dev.quokkify.service.MockApiService;
import dev.quokkify.util.JsonConverter;

import io.restassured.response.ValidatableResponse;
import org.apache.commons.lang3.RandomStringUtils;
import org.apache.hc.core5.http.HttpStatus;

public class MockApiHelper {

  private static final MockApiService MOCK_API_SERVICE = new MockApiService();

  private MockApiHelper() {
  }

  public static CatFactPojo getCatFact() {
    return JsonConverter.fromString(
        getCatFact(HttpStatus.SC_OK).extract().asString(),
        CatFactPojo.class);
  }

  private static ValidatableResponse getCatFact(int expectedStatusCode) {
    return getCatFactResponse().statusCode(expectedStatusCode);
  }

  public static ReqresUserPojo.Response createUser() {
    ReqresUserPojo.Request requestPojo = new ReqresUserPojo.Request(
        RandomStringUtils.insecure().nextAlphabetic(10),
        RandomStringUtils.insecure().nextAlphabetic(8)
    );
    ValidatableResponse validatableResponse = MOCK_API_SERVICE.createUser(requestPojo)
        .statusCode(HttpStatus.SC_CREATED);
    return JsonConverter.fromString(
        validatableResponse.extract().asString(),
        ReqresUserPojo.Response.class);
  }

  public static ValidatableResponse getCatFactResponse() {
    return MOCK_API_SERVICE.getFact();
  }
}
