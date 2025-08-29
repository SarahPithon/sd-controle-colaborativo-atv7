package br.com.controle_colaborativo;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.*;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

public class RelatorioLocalManager {
    private final String nomeCliente;
    private final String diretorioRelatorios;
    private final Gson gson;
    
    public RelatorioLocalManager(String nomeCliente) {
        this.nomeCliente = nomeCliente;
        this.diretorioRelatorios = "relatorios_locais";
        this.gson = new Gson();
        criarDiretorioSeNaoExistir();
    }
    
    private void criarDiretorioSeNaoExistir() {
        try {
            Path path = Paths.get(diretorioRelatorios);
            if (!Files.exists(path)) {
                Files.createDirectories(path);
                System.out.println("Diretório de relatórios criado: " + diretorioRelatorios);
            }
        } catch (IOException e) {
            System.err.println("Erro ao criar diretório de relatórios: " + e.getMessage());
        }
    }
    
    public void salvarRelatorioLocal(String relatorioJson) {
        try {
            JsonObject jsonObject = JsonParser.parseString(relatorioJson).getAsJsonObject();
            
            String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
            
            String nomeArquivo = String.format("%s_copia_relatorio_%s.json", nomeCliente, timestamp);
            String caminhoArquivo = Paths.get(diretorioRelatorios, nomeArquivo).toString();
            
            jsonObject.addProperty("cliente_copia", nomeCliente);
            jsonObject.addProperty("timestamp_copia", timestamp);
            
            try (FileWriter writer = new FileWriter(caminhoArquivo)) {
                gson.toJson(jsonObject, writer);
                System.out.println("Cópia do relatório salva: " + nomeArquivo);
            }
            
        } catch (Exception e) {
            System.err.println("Erro ao salvar cópia do relatório: " + e.getMessage());
        }
    }
    
    public void atualizarRelatorioLocal(String relatorioJson) {
        try {
            JsonObject jsonObject = JsonParser.parseString(relatorioJson).getAsJsonObject();
            
            String arquivoMaisRecente = encontrarArquivoMaisRecente();
            
            if (arquivoMaisRecente != null) {
                String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
                jsonObject.addProperty("cliente_copia", nomeCliente);
                jsonObject.addProperty("timestamp_atualizacao", timestamp);
                
                try (FileWriter writer = new FileWriter(arquivoMaisRecente)) {
                    gson.toJson(jsonObject, writer);
                    System.out.println("Relatório local atualizado: " + arquivoMaisRecente);
                }
            } else {
                salvarRelatorioLocal(relatorioJson);
            }
            
        } catch (Exception e) {
            System.err.println("Erro ao atualizar relatório local: " + e.getMessage());
        }
    }
    
    private String encontrarArquivoMaisRecente() {
        try {
            Path dir = Paths.get(diretorioRelatorios);
            if (!Files.exists(dir)) {
                return null;
            }
            
            String prefixo = nomeCliente + "_copia_relatorio_";
            
            return Files.list(dir)
                    .filter(path -> path.getFileName().toString().startsWith(prefixo))
                    .filter(path -> path.getFileName().toString().endsWith(".json"))
                    .max((p1, p2) -> {
                        try {
                            return Files.getLastModifiedTime(p1).compareTo(Files.getLastModifiedTime(p2));
                        } catch (IOException e) {
                            return 0;
                        }
                    })
                    .map(Path::toString)
                    .orElse(null);
                    
        } catch (IOException e) {
            System.err.println("Erro ao buscar arquivo mais recente: " + e.getMessage());
            return null;
        }
    }
    
    public String lerRelatorioLocal() {
        String arquivoMaisRecente = encontrarArquivoMaisRecente();
        
        if (arquivoMaisRecente == null) {
            System.out.println("Nenhuma cópia local de relatório encontrada");
            return null;
        }
        
        try {
            String conteudo = Files.readString(Paths.get(arquivoMaisRecente));
            System.out.println("Relatório local carregado: " + arquivoMaisRecente);
            return conteudo;
        } catch (IOException e) {
            System.err.println("Erro ao ler relatório local: " + e.getMessage());
            return null;
        }
    }
    
    public void listarRelatoriosLocais() {
        try {
            Path dir = Paths.get(diretorioRelatorios);
            if (!Files.exists(dir)) {
                System.out.println("Nenhum diretório de relatórios encontrado");
                return;
            }
            
            String prefixo = nomeCliente + "_copia_relatorio_";
            
            System.out.println("=== Relatórios Locais de " + nomeCliente + " ===");
            Files.list(dir)
                    .filter(path -> path.getFileName().toString().startsWith(prefixo))
                    .filter(path -> path.getFileName().toString().endsWith(".json"))
                    .forEach(path -> {
                        try {
                            String nome = path.getFileName().toString();
                            String modificacao = Files.getLastModifiedTime(path).toString();
                            System.out.println("- " + nome + " (modificado: " + modificacao + ")");
                        } catch (IOException e) {
                            System.err.println("Erro ao listar arquivo: " + path);
                        }
                    });
                    
        } catch (IOException e) {
            System.err.println("Erro ao listar relatórios locais: " + e.getMessage());
        }
    }
}