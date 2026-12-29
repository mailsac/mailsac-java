package com.mailsac;

/** The API refused a request, or there was no connection to it. */
public class MailsacException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    /** The HTTP status of the answer, or 0. */
    private final int status;

    MailsacException(String message, int status, Throwable cause) {
        super(message, cause);
        this.status = status;
    }

    /**
     * The HTTP status of the answer.
     *
     * @return the status, or 0 when there was no answer
     */
    public int status() {
        return status;
    }
}
