package io.github.mahe9041.stickerstudio;

/** A pack that breaks a rule. The message is shown to the user as it is. */
final class PackException extends Exception {
    private static final long serialVersionUID = 1L;

    PackException(String message) {
        super(message);
    }
}
