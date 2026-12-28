package br.com.padaria3irmaos.model;

import java.math.BigDecimal;
import java.util.Locale;

public record Item(long id,String code,String barcode,String name,long categoryId,String category,
                   String unit,String origin,boolean active,boolean available,boolean tracked,
                   BigDecimal minimum,BigDecimal balance,Long priceId,BigDecimal price,long version) {
    public String status() {
        if (!active) return "Inativo";
        if (!available) return "Indisponível";
        if (price == null) return "Sem preço";
        if (tracked && balance.signum()==0) return "Esgotado";
        if (low()) return "Repor";
        return "Disponível";
    }
    public boolean low() { return tracked && balance.compareTo(minimum)<=0; }
    public boolean matches(String query) {
        String q = query.strip().toLowerCase(Locale.ROOT);
        return code.toLowerCase(Locale.ROOT).contains(q) || name.toLowerCase(Locale.ROOT).contains(q)
                || category.toLowerCase(Locale.ROOT).contains(q) || barcode!=null && barcode.contains(q);
    }
    @Override public String toString() { return code + " · " + name + " (" + unit + ")"; }
}
