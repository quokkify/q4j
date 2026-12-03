package dev.quokkify.sample.test.unit;

import org.apache.http.HttpStatus;
import org.testng.annotations.Test;

public class OldImportUnitTest {

  @Test
  public void mapsStatus() {
    assertStatus(HttpStatus.SC_OK);
  }
}
