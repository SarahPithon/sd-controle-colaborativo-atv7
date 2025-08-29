package br.com.controle_colaborativo;

import java.io.*;
import java.net.*;
import java.util.Scanner;

public class Cliente2 {
    
    private final String HOST_COORDENADOR;
    private final int PORTA_COORDENADOR;
    private final String NOME_USUARIO;
    
    private Socket socket;
    private PrintWriter writer;
    private BufferedReader reader;
    private volatile boolean conectado;
    private volatile int clockLamport; 
    private volatile boolean processandoRelatorio; 
    
    private MulticastManager multicastManager; 
    private RelatorioLocalManager relatorioLocalManager; 
    
    public Cliente2(String host, int porta, String nomeUsuario) {
        this.HOST_COORDENADOR = host;
        this.PORTA_COORDENADOR = porta;
        this.NOME_USUARIO = nomeUsuario;
        this.conectado = false;
        this.clockLamport = 0;
        this.processandoRelatorio = false;
        this.multicastManager = new MulticastManager();
        this.relatorioLocalManager = new RelatorioLocalManager(nomeUsuario);
    }
    
    public boolean conectar() {
        try {
            socket = new Socket(HOST_COORDENADOR, PORTA_COORDENADOR);
            writer = new PrintWriter(socket.getOutputStream(), true);
            reader = new BufferedReader(new InputStreamReader(socket.getInputStream()));
            conectado = true;
            
            if (multicastManager.inicializar()) {
                multicastManager.iniciarEscuta(new MulticastManager.RelatorioListener() {
                    @Override
                    public void onRelatorioRecebido(String relatorioJson) {
                        relatorioLocalManager.atualizarRelatorioLocal(relatorioJson);
                        System.out.println("\n[INFO] Relatório atualizado recebido e salvo localmente.");
                    }
                });
                System.out.println("Multicast inicializado com sucesso.");
            } else {
                System.err.println("Falha ao inicializar multicast.");
            }
            
            System.out.println("Cliente " + NOME_USUARIO + " conectado ao coordenador em " + HOST_COORDENADOR + ":" + PORTA_COORDENADOR);
            
            Thread threadReceberRespostas = new Thread(this::receberRespostas);
            threadReceberRespostas.setName("Thread-Receber-Respostas-" + NOME_USUARIO);
            threadReceberRespostas.setDaemon(true);
            threadReceberRespostas.start();
            
            enviarMensagem("Conectado", TipoMensagem.CONEXAO);
            
            return true;
            
        } catch (IOException e) {
            System.err.println("Erro ao conectar com o coordenador: " + e.getMessage());
            return false;
        }
    }
    
    public void enviarMensagem(String conteudo, TipoMensagem tipo) {
        if (conectado && writer != null) {
            try {
                clockLamport++;
                
                Mensagem mensagem = new Mensagem("coordenador", NOME_USUARIO, clockLamport, tipo, conteudo);
                String mensagemJson = mensagemParaJson(mensagem);
                
                writer.println(mensagemJson);
                System.out.println("Mensagem enviada com clock " + clockLamport + ": " + mensagem);
                
            } catch (Exception e) {
                System.err.println("Erro ao enviar mensagem: " + e.getMessage());
                if (socket != null && socket.isClosed()) {
                    conectado = false;
                }
            }
        } else {
            System.err.println("Cliente não está conectado!");
        }
    }
    
    public void enviarMensagemRelatorio(Relatorio relatorio) {
        if (conectado && writer != null) {
            try {
                clockLamport++;
                
                Mensagem mensagem = new Mensagem("coordenador", NOME_USUARIO, clockLamport, TipoMensagem.RELATORIO, "Relatório de vendas");
                mensagem.setRelatorio(relatorio);
                
                String mensagemJson = mensagemParaJson(mensagem);
                
                writer.println(mensagemJson);
                System.out.println("Relatório enviado com clock " + clockLamport + ": " + mensagem);
                
            } catch (Exception e) {
                System.err.println("Erro ao enviar relatório: " + e.getMessage());
                if (socket != null && socket.isClosed()) {
                    conectado = false;
                }
            }
        } else {
            System.err.println("Cliente não está conectado!");
        }
    }
    
    private void solicitarEntradaListaEspera() {
        synchronized (this) {
            clockLamport++;
            
            try {
                Mensagem mensagem = new Mensagem("Coordenador", NOME_USUARIO, clockLamport, TipoMensagem.SOLICITAR_LISTA_ESPERA, "Solicitação para entrar na lista de espera");
                String mensagemJson = mensagemParaJson(mensagem);
                
                writer.println(mensagemJson);
                writer.flush();
                
                System.out.println("[" + NOME_USUARIO + "] Solicitação de lista de espera enviada com clock: " + clockLamport);
                
            } catch (Exception e) {
                System.err.println("Erro ao solicitar entrada na lista de espera: " + e.getMessage());
            }
        }
    }
    
    private String mensagemParaJson(Mensagem mensagem) {
        try {
            String json = "{";
            json += "\"usuarioDestino\":\"" + mensagem.getUsuarioDestino() + "\",";
            json += "\"usuarioRemetente\":\"" + mensagem.getUsuarioRemetente() + "\",";
            json += "\"clock\":" + mensagem.getClock() + ",";
            json += "\"tipo\":\"" + mensagem.getTipo() + "\",";
            json += "\"conteudo\":\"" + mensagem.getConteudo() + "\"";
            

            if (mensagem.getRelatorio() != null) {
                Relatorio rel = mensagem.getRelatorio();
                json += ",\"relatorio\":{";
                json += "\"horarioInicio\":\"" + rel.getHorarioInicio() + "\",";
                json += "\"horarioTermino\":\"" + rel.getHorarioTermino() + "\",";
                json += "\"quantidadeVendas\":" + rel.getQuantidadeVendas() + ",";
                json += "\"valorVendas\":" + rel.getValorVendas();
                json += "}";
            }
            
            json += "}";
            return json;
        } catch (Exception e) {
            System.err.println("Erro ao converter mensagem para JSON: " + e.getMessage());
            return null;
        }
    }
    
    private void receberRespostas() {
        try {
            String resposta;
            while (conectado && (resposta = reader.readLine()) != null) {
                System.out.println("[" + NOME_USUARIO + "] [RECEBIDO] Mensagem do coordenador: " + resposta);
                
                int clockRecebido = extrairClockDaResposta(resposta);
                int clockAnterior = clockLamport;
                clockLamport = Math.max(clockLamport, clockRecebido) + 1;
                System.out.println("[" + NOME_USUARIO + "] [CLOCK] Clock anterior: " + clockAnterior + ", Clock recebido: " + clockRecebido + ", Novo clock: " + clockLamport);
                
                // Verifica se é uma mensagem SUA_VEZ_RELATORIO
                if (resposta.contains("SUA_VEZ_RELATORIO")) {
                    System.out.println("[" + NOME_USUARIO + "] [NOTIFICACAO] *** RECEBIDA MENSAGEM SUA_VEZ_RELATORIO ***");
                    System.out.println("[" + NOME_USUARIO + "] [ACAO] É minha vez de enviar o relatório!");
                    System.out.println("\n=== SUA VEZ DE ENVIAR O RELATÓRIO ===");
                    
                    processandoRelatorio = true;
                    processarSuaVezRelatorio();
                    processandoRelatorio = false;
                } else {
                    System.out.println("[" + NOME_USUARIO + "] [RESPOSTA] Resposta do coordenador (clock " + clockRecebido + "): " + resposta);
                }
            }
        } catch (IOException e) {
            if (conectado) {
                System.err.println("[" + NOME_USUARIO + "] [ERRO] Erro ao receber resposta: " + e.getMessage());
            }
        }
    }
    
    private void processarSuaVezRelatorio() {
        try {
            Scanner scanner = new Scanner(System.in);
            
            System.out.println("Agora é sua vez de enviar o relatório!");
            System.out.print("Horário de início (HH:mm): ");
            String horarioInicio = scanner.nextLine();
            
            System.out.print("Horário de término (HH:mm): ");
            String horarioTermino = scanner.nextLine();
            
            System.out.print("Quantidade de vendas: ");
            int quantidadeVendas = Integer.parseInt(scanner.nextLine());
            
            System.out.print("Valor total das vendas (R$): ");
            double valorVendas = Double.parseDouble(scanner.nextLine());
            

            Relatorio relatorio = new Relatorio(horarioInicio, horarioTermino, quantidadeVendas, valorVendas);
            

            enviarMensagemRelatorio(relatorio);
            
            System.out.println("Relatório enviado com sucesso!");
            
        } catch (NumberFormatException e) {
            System.err.println("Erro: Valores numéricos inválidos!");
        } catch (Exception e) {
            System.err.println("Erro ao enviar relatório: " + e.getMessage());
        }
    }
    
    private int extrairClockDaResposta(String respostaJson) {
        try {

            String clockPattern = "\"clock\":";
            int startIndex = respostaJson.indexOf(clockPattern);
            if (startIndex != -1) {
                startIndex += clockPattern.length();
                int endIndex = respostaJson.indexOf(",", startIndex);
                if (endIndex == -1) {
                    endIndex = respostaJson.indexOf("}", startIndex);
                }
                if (endIndex != -1) {
                    String clockStr = respostaJson.substring(startIndex, endIndex).trim();
                    return Integer.parseInt(clockStr);
                }
            }
            return 0;
        } catch (Exception e) {
            return 0;
        }
    }
    
    public void desconectar() {
        try {
            conectado = false;
            

            if (multicastManager != null) {
                multicastManager.parar();
            }
            
            if (writer != null) {
                writer.close();
            }
            if (reader != null) {
                reader.close();
            }
            if (socket != null) {
                socket.close();
            }
            
            System.out.println("Cliente " + NOME_USUARIO + " desconectado.");
            
        } catch (IOException e) {
            System.err.println("Erro ao desconectar: " + e.getMessage());
        }
    }
    
    public boolean isConectado() {
        return conectado;
    }
    
    public String getNomeUsuario() {
        return NOME_USUARIO;
    }
    
    private void exibirMenu() {
        System.out.println("=== MENU DO CLIENTE ====");
        System.out.println("1. Enviar mensagem de texto");
        System.out.println("2. Solicitar modificação de relatório");
        System.out.println("3. Visualizar relatório local");
        System.out.println("4. Sair");
    }
    
    private void enviarRelatorio(Scanner scanner) {
        try {
            System.out.println("=== SOLICITAÇÃO DE MODIFICAÇÃO DE RELATÓRIO ===");
            

            solicitarEntradaListaEspera();
            
            System.out.println("Solicitação enviada! Você foi adicionado à lista de espera.");
            System.out.println("Aguarde sua vez para enviar o relatório...");
            
        } catch (Exception e) {
            System.out.println("Erro ao solicitar modificação: " + e.getMessage());
        }
    }
    

    
    public static void main(String[] args) {
        Cliente2 cliente = new Cliente2("localhost", 9000, "Cliente2");
        
        if (cliente.conectar()) {
            Scanner scanner = new Scanner(System.in);
            
            while (cliente.isConectado()) {
    
                if (cliente.processandoRelatorio) {
                    try {
                        Thread.sleep(100);
                        continue;
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
                
                cliente.exibirMenu();
                System.out.print("Escolha uma opção: ");
                String opcao = scanner.nextLine();
                
                switch (opcao) {
                    case "1":
                        System.out.print("Digite a mensagem: ");
                        String mensagem = scanner.nextLine();
                        cliente.enviarMensagem(mensagem, TipoMensagem.TEXTO);
                        break;
                    case "2":
                        cliente.enviarRelatorio(scanner);
                        break;
                    case "3":
                        String conteudo = cliente.relatorioLocalManager.lerRelatorioLocal();
                        if (conteudo != null) {
                            System.out.println("\n=== CONTEÚDO DO RELATÓRIO LOCAL ====");
                            System.out.println(conteudo);
                            System.out.println("\n====================================");
                        } else {
                            System.out.println("\nNenhum relatório local encontrado.");
                        }
                        break;
                    case "4":
                        cliente.desconectar();
                        break;
                    default:
                        System.out.println("Opção inválida!");
                        break;
                }
                
                if (!cliente.isConectado()) {
                    break;
                }
            }
            
            scanner.close();
        }
    }
}