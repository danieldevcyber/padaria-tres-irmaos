package br.com.padaria3irmaos.model;

import java.math.BigDecimal;

public record Product(String code, String name, String category, String unit, BigDecimal price, int stock, int minimum, String status) {
    public String getCode() { return code; }
    public String getName() { return name; }
    public String getCategory() { return category; }
    public String getUnit() { return unit; }
    public BigDecimal getPrice() { return price; }
    public int getStock() { return stock; }
    public int getMinimum() { return minimum; }
    public String getStatus() { return status; }
}
