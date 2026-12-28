package br.com.padaria3irmaos.model;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import static br.com.padaria3irmaos.model.Values.*;

public record Checkout(UUID operation, long shift, List<Line> lines, Long customer, Method method,
                       BigDecimal received, boolean confirmed) {
    public Checkout { lines = List.copyOf(lines); }

    public enum Method {
        DINHEIRO("Dinheiro"), PIX("Pix"), CREDITO("Cartão de crédito");
        private final String label;
        Method(String label) { this.label=label; }
        @Override public String toString() { return label; }
    }
    public record Line(Item product, BigDecimal amount) {
        public Line {
            DomainException.require(product!=null && product.price()!=null,"Selecione um produto com preço.");
            amount=quantity(product.unit(),amount,false);
        }
        public BigDecimal subtotal() { return total(product.price(),amount); }
    }
    public record Result(long id,long number,BigDecimal amount,BigDecimal change) {}
    public BigDecimal amount() {
        return lines.stream().map(Line::subtotal).reduce(BigDecimal.ZERO,BigDecimal::add);
    }
    public BigDecimal change() {
        if (method!=Method.DINHEIRO) return BigDecimal.ZERO;
        var cash=decimal(received,2,false);
        DomainException.require(cash.compareTo(amount())>=0,"O dinheiro recebido é insuficiente.");
        return cash.subtract(amount());
    }
}
