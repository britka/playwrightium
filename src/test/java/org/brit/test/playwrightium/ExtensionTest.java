package org.brit.test.playwrightium;

import org.brit.driver.PlaywrightiumDriver;
import org.brit.options.PlaywrightiumOptions;
import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.testng.annotations.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

public class ExtensionTest {

    @Test
    public void loadsUnpackedChromiumExtension() throws Exception {
        Path extension = Paths.get("src/test/resources/extension").toAbsolutePath();
        PlaywrightiumOptions options = new PlaywrightiumOptions();
        options.setHeadless(false); // Chromium loads extensions only in headed mode (use xvfb on CI)
        options.setUserDataDir(Files.createTempDirectory("pw-profile"));
        options.setLaunchArgs(List.of(
                "--disable-extensions-except=" + extension,
                "--load-extension=" + extension));

        WebDriver driver = new PlaywrightiumDriver(options);
        try {
            driver.get("https://testpages.eviltester.com/");
            assertThat(driver.findElement(By.tagName("html")).getDomAttribute("data-test-extension"))
                    .isEqualTo("loaded");
        } finally {
            driver.quit();
        }
    }
}
