package br.com.padaria3irmaos.controller;

import javafx.css.PseudoClass;
import javafx.scene.layout.GridPane;

/** Alterna entre duas colunas e duas linhas sem recriar os controles ou perder a seleção. */
public final class ResponsivePair extends GridPane {
    private static final PseudoClass STACKED = PseudoClass.getPseudoClass("stacked");
    private double breakpoint = 600;

    public ResponsivePair() {
        setMinWidth(0);
        setHgap(12);
        setVgap(10);
        widthProperty().addListener((obs, oldWidth, width) -> {
            boolean stacked = width.doubleValue() < breakpoint;
            var second = getChildren().get(1);
            setColumnIndex(second, stacked ? 0 : 1);
            setRowIndex(second, stacked ? 1 : 0);
            pseudoClassStateChanged(STACKED, stacked);
        });
    }

    public double getBreakpoint() { return breakpoint; }
    public void setBreakpoint(double value) { breakpoint = value; }
}
