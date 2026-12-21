package org.brit.driver.adapters;

import com.codeborne.selenide.impl.WebElementSource;
import com.microsoft.playwright.ElementHandle;
import com.microsoft.playwright.JSHandle;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.PlaywrightException;
import org.brit.element.converters.ElementHandleConverter;
import org.brit.element.PlaywrightWebElement;
import org.jspecify.annotations.Nullable;
import org.openqa.selenium.NoSuchWindowException;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.WrapsElement;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.IntStream;

public class JsExecutionAdapter {
  private static final ElementHandleConverter converter = new ElementHandleConverter();
  /** How long to wait for the close event of a page that closed itself during a script, in milliseconds. */
  private static final double CLOSE_TIMEOUT = 1_000;

  /**
   * Executes a JavaScript script on a Playwright page.
   *
   * @param page   The Playwright page object where the script will be executed.
   * @param script The JavaScript code to be executed.
   * @param args   The arguments to pass to the script.
   * @return The result of executing the script, or {@code null} when the script closed the page
   * (for example {@code window.close()}), as with ChromeDriver.
   * @throws NoSuchWindowException if the page was closed before the call.
   */
  public @Nullable Object executeScript(Page page, String script, Object... args) {
    return runOnOpenPage(page, () -> evaluate(page, script, args));
  }

  private Object evaluate(Page page, String script, Object... args) {
    String modifiedScript = removeReturnKeyword(script);

    var arguments = args.length > 0 ? transformArguments(args) : List.of();
    JSHandle jsHandle = page.evaluateHandle("(arguments) => " + modifiedScript, arguments);
    String type = jsHandle.evaluate(
        """
            (node) => {
                if (node instanceof HTMLCollection) return 'HTMLCollection';
                if (node instanceof HTMLElement) return 'HTMLElement';
                if (Array.isArray(node)) return 'Array';
                return 'Other';
            }
            """).toString();

    return switch (type) {
      case "HTMLCollection" -> processHtmlCollection(page, jsHandle);
      case "HTMLElement" -> converter.toPwElement(page, jsHandle.asElement());
      case "Array" -> processArray(page, jsHandle);
      default -> jsHandle.jsonValue();
    };
  }

  /**
   * Executes an asynchronous JavaScript script on a Playwright page.
   *
   * @param page   The Playwright page object where the script will be executed.
   * @param script The JavaScript code to be executed.
   * @param args   The arguments to pass to the script.
   * @return A promise of the result of executing the asynchronous script, or {@code null} when the
   * script closed the page.
   * @throws NoSuchWindowException if the page was closed before the call.
   */
  public @Nullable Object executeAsyncScript(Page page, String script, Object... args) {
    return runOnOpenPage(page, () -> evaluateAsync(page, script, args));
  }

  /**
   * Runs a script on a page that must be open. A script that closes the page itself ends with a
   * target-closed error: then the call succeeds with {@code null}. Any other error is thrown.
   */
  private @Nullable Object runOnOpenPage(Page page, Supplier<Object> script) {
    if (page.isClosed()) {
      throw new NoSuchWindowException("No such window: the page has already been closed");
    }
    try {
      return script.get();
    } catch (PlaywrightException e) {
      if (isTargetClosed(e) && closedDuringScript(page)) {
        return null;
      }
      throw e;
    }
  }

  /** Playwright's {@code TargetClosedError} is an internal class, so the error is recognized by its message. */
  private boolean isTargetClosed(PlaywrightException e) {
    return e.getMessage() != null && e.getMessage().contains("has been closed");
  }

  /** The error can arrive before the page's close event, so the event is waited for briefly. */
  private boolean closedDuringScript(Page page) {
    if (page.isClosed()) {
      return true;
    }
    try {
      page.waitForClose(new Page.WaitForCloseOptions().setTimeout(CLOSE_TIMEOUT), () -> {});
      return true;
    } catch (PlaywrightException e) {
      // The close event may have fired just before waiting started.
      return page.isClosed();
    }
  }

  private Object evaluateAsync(Page page, String script, Object... args) {
    String modifiedScript = removeReturnKeyword(script);
    if (args.length > 0) {
      return page.evaluate("async () => {%s}".formatted(modifiedScript), transformArguments(args));
    } else {
      return page.evaluate("async () => {%s}".formatted(modifiedScript));
    }
  }

  private String removeReturnKeyword(String script) {
    return script.replaceFirst("^return", "").trim();
  }

  private List<PlaywrightWebElement> processHtmlCollection(Page page, JSHandle jsHandle) {
    int length = (int) page.evaluate("node => node.length", jsHandle);
    return IntStream.range(0, length)
        .mapToObj(i -> converter.toPwElement(page, page.evaluateHandle("node => node.item(%s)".formatted(i), jsHandle).asElement()))
        .toList();
  }

  private List<@Nullable String> processArray(Page page, JSHandle jsHandle) {
    int length = (int) page.evaluate("node => node.length", jsHandle);
    return IntStream.range(0, length)
        .mapToObj(i -> Optional.ofNullable(page.evaluate("node => node['%s']".formatted(i), jsHandle)).map(Object::toString).orElse(null))
        .toList();
  }

  private List<Object> transformArguments(Object... args) {
    return Arrays.stream(args)
        .map(this::transformArgument)
        .toList();
  }

  private Object transformArgument(Object arg) {
    if (arg instanceof WebElementSource) {
      return getElementHandleFrom((WebElementSource) arg);
    } else if (arg instanceof WrapsElement) {
      return getElementHandleFrom((WrapsElement) arg);
    } else if (arg instanceof WebElement) {
      return getElementHandleFrom((WebElement) arg);
    } else if (arg instanceof Collection) {
      return transformCollection((Collection<?>) arg);
    }
    return arg;
  }

  private Object transformCollection(Collection<?> collection) {
    if (collection.isEmpty()) return List.of();

    if (collection.iterator().next() instanceof WebElement) {
      return collection.stream()
          .map(e -> ((PlaywrightWebElement) e).getLocator().elementHandle())
          .toList();
    }
    return List.copyOf(collection);
  }

  private ElementHandle getElementHandleFrom(WebElementSource source) {
    return ((PlaywrightWebElement) source.getWebElement()).getLocator().elementHandle();
  }

  private ElementHandle getElementHandleFrom(WrapsElement wrapsElement) {
    return ((PlaywrightWebElement) wrapsElement.getWrappedElement()).getElementHandle();
  }

  private ElementHandle getElementHandleFrom(WebElement webElement) {
    return ((PlaywrightWebElement) webElement).getLocator().elementHandle();
  }
}
