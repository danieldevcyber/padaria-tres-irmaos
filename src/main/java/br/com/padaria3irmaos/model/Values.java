package br.com.padaria3irmaos.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.util.Locale;
import static br.com.padaria3irmaos.model.DomainException.require;

public final class Values {
    private Values() {}
    public static final Locale BR = Locale.forLanguageTag("pt-BR");
    public static String required(String raw, int limit, String label) {
        String value = optional(raw);
        require(value != null && value.length() <= limit, label + " deve ter entre 1 e " + limit + " caracteres.");
        return value;
    }
    public static String optional(String raw) {
        return raw == null || raw.isBlank() ? null : raw.strip();
    }
    public static BigDecimal parse(String raw) {
        String text = raw == null ? "" : raw.strip();
        require(text.matches("[0-9]{1,14}([,.][0-9]{1,4})?"), "Informe um número válido, sem separador de milhar.");
        return new BigDecimal(text.replace(',', '.'));
    }
    public static BigDecimal decimal(BigDecimal value, int scale, boolean allowZero) {
        require(value != null && value.signum() >= (allowZero ? 0 : 1),
                allowZero ? "O valor não pode ser negativo." : "Informe um valor maior que zero.");
        require(value.stripTrailingZeros().scale() <= scale && value.precision() - value.scale() <= 14 - scale,
                "Valor fora do limite. Use até " + scale + " casas decimais.");
        return value.setScale(scale);
    }
    public static BigDecimal quantity(String unit, BigDecimal value, boolean zero) {
        if ("UN".equals(unit)) require(value != null && value.stripTrailingZeros().scale() <= 0,
                "A quantidade para UN deve ser inteira.");
        return decimal(value, 3, zero);
    }
    public static BigDecimal total(BigDecimal price, BigDecimal quantity) {
        return decimal(price.multiply(quantity).setScale(2, RoundingMode.HALF_UP), 2, true);
    }
    public static String money(BigDecimal value) {
        return value == null ? "—" : NumberFormat.getCurrencyInstance(BR).format(value);
    }
    public static String number(BigDecimal value) {
        return value == null ? "—" : value.stripTrailingZeros().toPlainString().replace('.', ',');
    }
    public static String price(BigDecimal value) {
        return value != null && value.stripTrailingZeros().scale() > 2 ? "R$ " + number(value) : money(value);
    }
}
