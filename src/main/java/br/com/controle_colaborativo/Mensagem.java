package br.com.controle_colaborativo;

import java.io.Serializable;

public class Mensagem implements Serializable {
    
    private static final long serialVersionUID = 1L;
    
    private String usuarioDestino;
    private String usuarioRemetente;
    private int clock; 
    private TipoMensagem tipo;
    private String conteudo;
    private Relatorio relatorio; 
    
    public Mensagem() {
        this.clock = 0;
    }
    
    public Mensagem(String usuarioDestino, String usuarioRemetente, int clock, TipoMensagem tipo, String conteudo) {
        this.usuarioDestino = usuarioDestino;
        this.usuarioRemetente = usuarioRemetente;
        this.clock = clock;
        this.tipo = tipo;
        this.conteudo = conteudo;
    }
    
    public Mensagem(String usuarioDestino, String usuarioRemetente, int clock, TipoMensagem tipo, String conteudo, Relatorio relatorio) {
        this.usuarioDestino = usuarioDestino;
        this.usuarioRemetente = usuarioRemetente;
        this.clock = clock;
        this.tipo = tipo;
        this.conteudo = conteudo;
        this.relatorio = relatorio;
    }
    
    public String getUsuarioDestino() {
        return usuarioDestino;
    }
    
    public void setUsuarioDestino(String usuarioDestino) {
        this.usuarioDestino = usuarioDestino;
    }
    
    public String getUsuarioRemetente() {
        return usuarioRemetente;
    }
    
    public void setUsuarioRemetente(String usuarioRemetente) {
        this.usuarioRemetente = usuarioRemetente;
    }
    
    public int getClock() {
        return clock;
    }
    
    public void setClock(int clock) {
        this.clock = clock;
    }
    
    public TipoMensagem getTipo() {
        return tipo;
    }
    
    public void setTipo(TipoMensagem tipo) {
        this.tipo = tipo;
    }
    
    public String getConteudo() {
        return conteudo;
    }
    
    public void setConteudo(String conteudo) {
        this.conteudo = conteudo;
    }
    
    public Relatorio getRelatorio() {
        return relatorio;
    }
    
    public void setRelatorio(Relatorio relatorio) {
        this.relatorio = relatorio;
    }
    
    @Override
    public String toString() {
        return "Mensagem{" +
                "usuarioDestino='" + usuarioDestino + '\'' +
                ", usuarioRemetente='" + usuarioRemetente + '\'' +
                ", clock=" + clock +
                ", tipo=" + tipo +
                ", conteudo='" + conteudo + '\'' +
                ", relatorio=" + relatorio +
                '}';
    }
}