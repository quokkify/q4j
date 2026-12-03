package dev.quokkify.sample.test.api;

import org.apache.http.HttpStatus;
import org.testng.annotations.Test;

public class OldImportLiteralTest {

  @Test
  public void passesLiteral() {
    steps.verify().verifyResponseStatusCode(response, 200);
  }
}
