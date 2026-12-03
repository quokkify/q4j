package dev.quokkify.test;

import java.util.ArrayList;
import java.util.List;

import dev.quokkify.annotation.Sequential;
import dev.quokkify.listener.lifecycle.SuiteListener;

import org.assertj.core.api.Assertions;
import org.testng.annotations.Test;
import org.testng.xml.XmlClass;
import org.testng.xml.XmlInclude;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;

public class SequentialAnnotationTest {

  private static final String CONCURRENCY = "Concurrency";
  private static final String SEQUENTIAL = "Sequential";

  @Test(description = "Regression guard: @Sequential methods go to the Sequential test")
  public void testSequentialMethodsLandInSequential() {
    List<XmlTest> generated = alter(new SuiteListener());

    Assertions.assertThat(generated).extracting(XmlTest::getName).containsExactly(CONCURRENCY, SEQUENTIAL);
    Assertions.assertThat(includedMethods(generated, CONCURRENCY)).containsExactly("concurrent");
    Assertions.assertThat(includedMethods(generated, SEQUENTIAL)).containsExactly("sequential");
  }

  private static List<XmlTest> alter(SuiteListener listener) {
    XmlSuite suite = new XmlSuite();
    suite.setName("Sequential fixture");
    XmlTest test = new XmlTest(suite);
    test.setName("Fixture");
    test.setXmlClasses(List.of(new XmlClass(FixtureTest.class)));
    List<XmlSuite> suites = new ArrayList<>(List.of(suite));
    listener.alter(suites);
    Assertions.assertThat(suites).as("Generated suites").hasSize(1);
    return suites.get(0).getTests();
  }

  private static List<String> includedMethods(List<XmlTest> tests, String testName) {
    return tests.stream()
        .filter(test -> testName.equals(test.getName()))
        .flatMap(test -> test.getClasses().stream())
        .flatMap(xmlClass -> xmlClass.getIncludedMethods().stream())
        .map(XmlInclude::getName)
        .toList();
  }

  // Disabled so the outer run skips the fixture methods; only the generated suite structure is inspected.
  public static class FixtureTest {

    @Test(enabled = false)
    public void concurrent() {
    }

    @Sequential
    @Test(enabled = false)
    public void sequential() {
    }
  }
}
