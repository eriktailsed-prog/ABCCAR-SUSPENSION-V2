package br.eriktails.abccar.ui;

import br.eriktails.abccar.core.ColorLight;

/**
 * Pure local draft state for the lighting picker: selecting a swatch only
 * changes the draft used by the on-screen preview. Cancel restores the saved
 * value without sending anything; commit is only called after a successful
 * save/remove operation.
 */
public final class LightDraft {

    private final ColorLight.Command command;
    private ColorLight.Colors saved;
    private ColorLight.Colors draft;

    public LightDraft(ColorLight.Command command, ColorLight.Colors saved) {
        this.command = command == null ? ColorLight.Command.BACKLIGHT : command;
        this.saved = saved == null ? ColorLight.Colors.BLACK : saved;
        this.draft = this.saved;
    }

    public ColorLight.Command getCommand() {
        return command;
    }

    public ColorLight.Colors getSaved() {
        return saved;
    }

    public ColorLight.Colors getDraft() {
        return draft;
    }

    public void select(ColorLight.Colors color) {
        if (color != null) draft = color;
    }

    /** Discards the local selection and restores the previously saved color. */
    public void cancel() {
        draft = saved;
    }

    /** Records the saved color after the module accepted the operation. */
    public void commit() {
        saved = draft;
    }
}
