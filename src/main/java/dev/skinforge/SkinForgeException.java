package dev.skinforge;

/** An expected, user-facing failure. The message is a translation key so the UI can localise it. */
public class SkinForgeException extends Exception {
    private final transient Object[] args;

    public SkinForgeException(String translationKey, Object... args) {
        super(translationKey);
        this.args = args;
    }

    public SkinForgeException(Throwable cause, String translationKey, Object... args) {
        super(translationKey, cause);
        this.args = args;
    }

    public String translationKey() {
        return getMessage();
    }

    public Object[] args() {
        return args == null ? new Object[0] : args;
    }
}
