package br.com.padaria3irmaos.model;

import java.util.Locale;
import static br.com.padaria3irmaos.model.DomainException.require;

public final class Document {
    private Document() {}

    /** Validação local dos dígitos do CPF e CNPJ, inclusive a base alfanumérica. */
    public static String normalize(String input, boolean required) {
        if (!required && (input==null || input.isBlank())) return null;
        String value=input==null?"":input.strip().toUpperCase(Locale.ROOT).replaceAll("[./ -]","");
        boolean cpf=value.matches("[0-9]{11}");
        require((cpf || value.matches("[A-Z0-9]{12}[0-9]{2}")) && value.chars().distinct().count()>1,
                "Informe um CPF ou CNPJ válido.");
        for (int length=value.length()-2;length<value.length();length++) {
            int sum=0;
            for (int i=0;i<length;i++) {
                int weight=cpf?length+1-i:2+(length-1-i)%8;
                sum+=(value.charAt(i)-'0')*weight;
            }
            int digit=sum%11<2?0:11-sum%11;
            require(value.charAt(length)-'0'==digit,"Dígitos verificadores do CPF ou CNPJ inválidos.");
        }
        return value;
    }
}
