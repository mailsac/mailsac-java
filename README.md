# Mailsac for Java

Receive and check emails in your tests: sign-up links, one-time codes, password resets.

```xml
<dependency>
  <groupId>com.mailsac</groupId>
  <artifactId>mailsac</artifactId>
  <version>1.0.0</version>
  <scope>test</scope>
</dependency>
```

With Gradle: `testImplementation("com.mailsac:mailsac:1.0.0")`

```java
import com.mailsac.*;

Mailsac mailsac = new Mailsac(); // reads the key from MAILSAC_KEY
String address = mailsac.newAddress("signup");

signUpInYourApp(address);

Message email = mailsac.waitForEmail(address, new Search().subject("Confirm"));
email.code();  // "482913"
email.links(); // ["https://example.com/confirm?token=…"]
email.text();
```

The free plan includes an API key: [mailsac.com/v2/credentials/keys](https://mailsac.com/v2/credentials/keys).

## A sign-up test with JUnit and Selenium

```java
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.mailsac.*;
import org.junit.jupiter.api.*;
import org.openqa.selenium.*;
import org.openqa.selenium.chrome.ChromeDriver;

class SignUpTest {
    static final Mailsac mailsac = new Mailsac();
    final WebDriver driver = new ChromeDriver();

    @Test
    void signUp() {
        String address = mailsac.newAddress("signup");
        driver.get("https://example.com/signup");
        driver.findElement(By.id("email")).sendKeys(address);
        driver.findElement(By.id("submit")).click();

        Message email = mailsac.waitForEmail(address, new Search().subject("Confirm"));
        driver.findElement(By.id("code")).sendKeys(email.code());
        driver.findElement(By.id("confirm")).click();

        assertEquals("Welcome", driver.findElement(By.tagName("h1")).getText());
    }

    @AfterEach
    void close() {
        driver.quit();
    }
}
```

When your email has a link instead of a code, open it with `driver.get(email.links().get(0))`.

`Search` can also look for the sender and wait longer than the usual 60 seconds:

```java
Search search = new Search().sender("no-reply@example.com").timeout(Duration.ofSeconds(90));
```

No email in time throws a `NoEmailException`, so the test fails with the address and what it waited for.

## The same address more than once

A new address for each test is the simplest: no old email can get in the way. When you need the same
one again, leave out what came before:

```java
Instant before = Instant.now();
requestANewCode(address);
Message email = mailsac.waitForEmail(address, new Search().since(before));
```

## Private addresses

Everyone can read mail to mailsac.com. For private mail, use your own domain or a name
like `yourteam.msdc.co`: `mailsac.newAddress("signup", "yourteam.msdc.co")`. Paid plans include both.

## Two-step login

```java
String code = mailsac.authenticatorCode("JBSWY3DPEHPK3PXP");
```

This is the code an authenticator app shows now. Pass the key your app shows beside the QR code, the
`otpauth://` link inside the QR code, or the ID of an authenticator you saved at mailsac.com.

## Check the HTML of an email

```java
HtmlCheck check = mailsac.checkHtml(mailsac.html(email), email.subject());
assertEquals(List.of(), check.fixes());
```

`fixes()` has a line for each thing that breaks in an email app, each broken link or image and each template field
that wasn't filled in. `notes()` has the smaller ones.

## Everything else

| | |
|---|---|
| `mailsac.list(address)` | the emails of an address, newest first, without their text |
| `mailsac.text(email)`, `.html(email)`, `.raw(email)` | the content of an email |
| `mailsac.delete(email)` | delete it |
| `email.fields()` | everything the API says about an email, as a map |

Java 11 or newer, no other packages needed. All calls of the API: [mailsac.com/docs/api](https://mailsac.com/docs/api).
