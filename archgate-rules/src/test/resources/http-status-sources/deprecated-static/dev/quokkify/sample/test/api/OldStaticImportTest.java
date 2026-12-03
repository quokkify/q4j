package dev.quokkify.sample.test.api;

import static org.apache.http.HttpStatus.SC_OK;

import org.testng.annotations.Test;

public class OldStaticImportTest {

  @Test
  public void passesConstants() {
    steps.verify().verifyResponseStatusCode(response, SC_OK);
  }
}
