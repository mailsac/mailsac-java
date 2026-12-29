package com.mailsac;

/** No matching email arrived in time. */
public class NoEmailException extends MailsacException {
    private static final long serialVersionUID = 1L;

    NoEmailException(String message) {
        super(message, 404, null);
    }
}
