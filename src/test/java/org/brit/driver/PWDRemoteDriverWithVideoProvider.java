package org.brit.driver;

import com.codeborne.selenide.WebDriverProvider;
import org.brit.options.PlaywrightiumOptions;
import org.openqa.selenium.Capabilities;
import org.openqa.selenium.WebDriver;

public class PWDRemoteDriverWithVideoProvider implements WebDriverProvider {
    @Override
    public WebDriver createDriver(Capabilities capabilities) {
        PlaywrightiumOptions chromeOptions = new PlaywrightiumOptions();
        chromeOptions.setConnectionByWS(false);
        chromeOptions.setHeadless(true);
        chromeOptions.setRecordVideo(true);
        chromeOptions.merge(capabilities);
        return new PlaywrightiumDriver(System.getProperty("remote.url", "http://localhost:4444/wd/hub"), chromeOptions);
    }
}
