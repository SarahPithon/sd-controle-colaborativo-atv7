package br.com.controle_colaborativo;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

public class Relatorio {
    private String horarioInicio;
    private String horarioTermino;
    private int quantidadeVendas;
    private double valorVendas;
    
    // Construtor padrão
    public Relatorio() {
    }
    
    public Relatorio(String horarioInicio, String horarioTermino, int quantidadeVendas, double valorVendas) {
        this.horarioInicio = horarioInicio;
        this.horarioTermino = horarioTermino;
        this.quantidadeVendas = quantidadeVendas;
        this.valorVendas = valorVendas;
    }
    
    public String getHorarioInicio() {
        return horarioInicio;
    }
    
    public void setHorarioInicio(String horarioInicio) {
        this.horarioInicio = horarioInicio;
    }
    
    public String getHorarioTermino() {
        return horarioTermino;
    }
    
    public void setHorarioTermino(String horarioTermino) {
        this.horarioTermino = horarioTermino;
    }
    
    public int getQuantidadeVendas() {
        return quantidadeVendas;
    }
    
    public void setQuantidadeVendas(int quantidadeVendas) {
        this.quantidadeVendas = quantidadeVendas;
    }
    
    public double getValorVendas() {
        return valorVendas;
    }
    
    public void setValorVendas(double valorVendas) {
        this.valorVendas = valorVendas;
    }
    
    public String toJson() {
        return String.format(
            "{\"horarioInicio\":\"%s\",\"horarioTermino\":\"%s\",\"quantidadeVendas\":%d,\"valorVendas\":%.2f}",
            horarioInicio, horarioTermino, quantidadeVendas, valorVendas
        );
    }
    
    @Override
    public String toString() {
        return String.format(
            "Relatorio{horarioInicio='%s', horarioTermino='%s', quantidadeVendas=%d, valorVendas=%.2f}",
            horarioInicio, horarioTermino, quantidadeVendas, valorVendas
        );
    }
}