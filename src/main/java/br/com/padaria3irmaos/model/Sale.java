package br.com.padaria3irmaos.model;

import java.math.BigDecimal;

public record Sale(String number, String time, String operator, String payment, BigDecimal total, String status) {
    public String getNumber() { return number; }
    public String getTime() { return time; }
    public String getOperator() { return operator; }
    public String getPayment() { return payment; }
    public BigDecimal getTotal() { return total; }
    public String getStatus() { return status; }
}
