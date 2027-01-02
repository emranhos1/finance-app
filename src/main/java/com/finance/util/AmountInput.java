package com.finance.util;

import javafx.scene.control.TextFormatter;
import javafx.scene.control.TextInputControl;

/** Every amount box: money has at most 2 decimals (the database columns are DECIMAL(15,2) and would round a third one). */
public final class AmountInput {
    private AmountInput() {}

    /** A third digit after the point cannot be typed or pasted. */
    public static void limit(TextInputControl... fields) {
        for (TextInputControl field : fields) {
            if (field == null) continue;
            field.setTextFormatter(new TextFormatter<String>(change ->
                    change.getControlNewText().matches("(?s).*\\.\\d{3}.*") ? null : change));
        }
    }
}
