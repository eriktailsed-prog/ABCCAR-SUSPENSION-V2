package br.eriktails.abccar.core;

/**
 * Immutable snapshot of a status update reported by the BLE module.
 * Fields that the frame did not carry a valid value for are {@code null}.
 */
public final class Status {

    public final ColorLight.Colors backlightColor;
    public final ColorLight.Colors specialColor;
    public final Integer backlightSeconds;
    public final Boolean autoEnabled;
    /** Selected command reported by the module, or {@code null} if unknown. */
    public final Command selected;
    public final boolean fullDown;

    public Status(ColorLight.Colors backlightColor,
                  ColorLight.Colors specialColor,
                  Integer backlightSeconds,
                  Boolean autoEnabled,
                  Command selected,
                  boolean fullDown) {
        this.backlightColor = backlightColor;
        this.specialColor = specialColor;
        this.backlightSeconds = backlightSeconds;
        this.autoEnabled = autoEnabled;
        this.selected = selected;
        this.fullDown = fullDown;
    }
}
