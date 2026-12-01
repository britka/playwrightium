# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## What this is

Playwrightium is a Selenium `WebDriver` implementation backed by Playwright Java, so existing Selenium/Selenide tests run on Playwright without rewriting. Published to Maven Central as `io.github.britka:playwrightium`. Java 17, Maven, Lombok.

## Commands

```sh
mvn -B install -DskipTests                                   # build
mvn test -Dtest=org.brit.test.selenide.local.**.*            # local Selenide tests (what CI runs)
mvn test -Dtest=org.brit.test.selenide.remote.**.*           # remote tests; need a Selenium Grid (see below)
mvn test -Dtest=PlaywrightiumBasicTests                      # plain-WebDriver tests
mvn test -Dtest=SelenideBasicTests#basicFunctionalTests      # single test method
mvn exec:java -e -D exec.mainClass=com.microsoft.playwright.CLI -D exec.args="install"            # install Playwright browsers
mvn exec:java -e -D exec.mainClass=com.microsoft.playwright.CLI -D exec.args="show-trace <zip>"   # view a trace (or ./viewTracing.sh <zip>)
mvn -P release deploy                                        # release: sources, javadoc, GPG signing, Sonatype staging
```

Remote tests expect a Grid at `http://localhost:4444/wd/hub` (override with `-Dremote.url=...`). Start one like CI does:
`docker run -d -p 4444:4444 --shm-size=2g -e SE_NODE_GRID_URL=http://localhost:4444 selenium/standalone-chromium` — without `SE_NODE_GRID_URL` Playwright tries to reach Chrome's CDP at the container's internal IP and times out. When mapping to another host port, set `SE_NODE_GRID_URL` to that port.

Tests use TestNG and hit live external sites (e.g. `testpages.herokuapp.com` / `testpages.eviltester.com`), so they need network access. Test driver providers run headed (`headless=false`) by default; CI wraps local tests in `xvfb-run`. Tests write artifacts to `build/` (videos, downloads, reports) and `tracing/`.

## Architecture

The core idea: implement Selenium interfaces by translating every call into Playwright `Page`/`Locator` operations.

- **`driver/PlaywrightiumDriver`** extends `RemoteWebDriver` and owns one `Playwright` → `BrowserContext` → current `Page`. All configuration comes from `PlaywrightiumOptions`. Two constructors:
  - local: launches a browser (or a device emulation profile, or a branded channel like `chrome`/`msedge` from `Browsers.channelBrowsers`);
  - remote (`connectUrl, options`): if `connectionByWS=true` rewrites the URL to a Moon-style `ws://.../playwright/<browser>/playwright-<version>` endpoint and calls `BrowserType.connect`; otherwise sets `SELENIUM_REMOTE_URL` so Playwright drives a Selenium Grid/Selenoid (Chromium only).
  Navigation, TargetLocator, Options/cookies, Timeouts and Window are implemented as inner classes of the driver.
- **Locator translation** (`PlaywrightiumDriver.getLocatorFromBy`): reads `By.Remotable` parameters (`using`/`value`) and maps each Selenium strategy to a Playwright selector. `locators/PlaywrightiumBy` defines custom `By`s whose `using` is `getByRole`, `getByText`, etc. and whose value is a list of args — new Playwright-native locators must be added both there and in this switch.
- **`driver/adapters/FindElementAdapter`** wraps a `Locator` into `element/PlaywrightWebElement` and converts Playwright errors to Selenium ones (`NoSuchElementException`, `InvalidSelectorException`). Elements are lazy `Locator`s, not element handles.
- **`driver/adapters/JsExecutionAdapter`** implements `executeScript`: strips a leading `return`, evaluates as `(arguments) => ...`, and converts returned DOM nodes back into `PlaywrightWebElement`s via `element/converters/ElementHandleConverter` (which builds a unique `nth-child` CSS path for the node).
- **Reflection into Playwright internals**: window handles use the private `guid` field of `PageImpl`'s superclass, and frame switching swaps the private `mainFrame` field of the page (restored by `defaultContent()`). These can break on Playwright upgrades — check them when bumping `playwright.version`.
- **Alerts** (`PlaywrightuimAlert`, note spelling): Playwright dialogs are event-driven, so the alert action must be registered *before* the action that triggers the dialog.
- **Selenide integration**: `additional/DownloadFileToFolderPW` replaces Selenide's download strategy via the SPI file `src/main/resources/META-INF/services/com.codeborne.selenide.impl.DownloadFileToFolder`. Selenide users plug the driver in via a `WebDriverProvider` (see `src/test/java/org/brit/driver/PW*Provider.java`) and `Configuration.browser = Provider.class.getName()`.
- **Options**: `PlaywrightiumOptions` extends `MutableCapabilities`; every setting is stored as a capability (so it survives `merge(capabilities)` from Selenide). Defaults: chromium, headed, videos to `build/video`. Device emulation profiles come from `src/main/resources/devices/deviceDescriptorsSource.json` (loaded by `emulation/DeviceUtils`).
- Nullability is annotated with JSpecify (`@Nullable`).
