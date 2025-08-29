package br.com.controle_colaborativo;

import java.io.*;
import java.net.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class Coordenador {
    
    private final int PORTA_SOCKET;
    
    private ServerSocket serverSocket;
    
    private ExecutorService executor;
    
    private volatile boolean ativo;
    
    private volatile int clockLamport;
    
    private List<Mensagem> mensagensRecebidas;
    
    private Queue<String> listaEspera;
    
    private Map<String, ClienteConectado> clientesConectados;
    
    private volatile String clienteAguardandoRelatorio;
    
    private MulticastManager multicastManager;
    

    private static class ClienteConectado {
        private final PrintWriter writer;
        private final String nomeCliente;
        
        public ClienteConectado(PrintWriter writer, String nomeCliente) {
            this.writer = writer;
            this.nomeCliente = nomeCliente;
        }
        
        public PrintWriter getWriter() {
            return writer;
        }
        
        public String getNomeCliente() {
            return nomeCliente;
        }
    }
    
    public Coordenador(int porta) {
        this.PORTA_SOCKET = porta;
        this.executor = Executors.newCachedThreadPool();
        this.ativo = false;
        this.clockLamport = 0;
        this.mensagensRecebidas = Collections.synchronizedList(new ArrayList<>());
        this.listaEspera = new LinkedList<>();
        this.clientesConectados = new ConcurrentHashMap<>();
        this.clienteAguardandoRelatorio = null;
        this.multicastManager = new MulticastManager();
    }
    
    public void iniciar() {
        try {
            serverSocket = new ServerSocket(PORTA_SOCKET);
            ativo = true;
            

            if (multicastManager.inicializar()) {
                System.out.println("Sistema multicast inicializado com sucesso");
            } else {
                System.err.println("Falha ao inicializar sistema multicast");
            }
            
            System.out.println("Coordenador iniciado na porta: " + PORTA_SOCKET);
            
            Thread threadReceberMensagens = new Thread(this::receberMensagens);
            threadReceberMensagens.setName("Thread-Receber-Mensagens");
            threadReceberMensagens.start();
            
        } catch (IOException e) {
            System.err.println("Erro ao iniciar coordenador: " + e.getMessage());
            e.printStackTrace();
        }
    }
    
    private void receberMensagens() {
        System.out.println("Thread de recebimento de mensagens iniciada...");
        
        while (ativo && !Thread.currentThread().isInterrupted()) {
            try {
                Socket clienteSocket = serverSocket.accept();
                
                executor.submit(() -> processarCliente(clienteSocket));
                
            } catch (IOException e) {
                if (ativo) {
                    System.err.println("Erro ao aceitar conexão: " + e.getMessage());
                }
            }
        }
    }
    
    private void processarCliente(Socket clienteSocket) {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(clienteSocket.getInputStream()));
             PrintWriter writer = new PrintWriter(
                clienteSocket.getOutputStream(), true)) {
            
            String nomeCliente = null;
            String mensagem;
            while ((mensagem = reader.readLine()) != null) {
                System.out.println("Mensagem recebida: " + mensagem);
                
                // Extrai o nome do cliente da primeira mensagem para registrá-lo
                if (nomeCliente == null) {
                    nomeCliente = extrairCampoJson(mensagem, "usuarioRemetente");
                    if (nomeCliente != null && !nomeCliente.isEmpty()) {
                        clientesConectados.put(nomeCliente, new ClienteConectado(writer, nomeCliente));
                        System.out.println("Cliente " + nomeCliente + " registrado como conectado");
                    }
                }
                
                String resposta = processarMensagem(mensagem);
                
                writer.println(resposta);
            }
            
        } catch (IOException e) {
            System.err.println("Erro ao processar cliente: " + e.getMessage());
        } finally {
            try {
                clienteSocket.close();
            } catch (IOException e) {
                System.err.println("Erro ao fechar socket do cliente: " + e.getMessage());
            }
        }
    }
    
    private String processarMensagem(String mensagemJson) {
        try {

            int clockRecebido = extrairClockDamensagem(mensagemJson);
            

            synchronized (this) {
                clockLamport = Math.max(clockLamport, clockRecebido) + 1;
            }
            

            Mensagem mensagem = jsonParaMensagem(mensagemJson);
            if (mensagem != null) {
                mensagensRecebidas.add(mensagem);
                

                if (mensagem.getTipo() == TipoMensagem.RELATORIO && mensagem.getRelatorio() != null) {
                    adicionarRelatorioAoArquivo(mensagem);
                    

                    String remetente = mensagem.getUsuarioRemetente();
                    if (clienteAguardandoRelatorio != null && clienteAguardandoRelatorio.equals(remetente)) {
                        System.out.println("Relatório recebido de " + remetente + ". Removendo da lista de espera.");
                        

                        listaEspera.remove(remetente);
                        clienteAguardandoRelatorio = null;
                        
                        System.out.println("Coordenador disponível para processar próximo cliente (" + listaEspera.size() + " na fila).");
                    }
                }
                

                if (mensagem.getTipo() == TipoMensagem.SOLICITAR_LISTA_ESPERA) {
                    String nomeCliente = mensagem.getUsuarioRemetente();
                    listaEspera.offer(nomeCliente);
                    System.out.println("Cliente " + nomeCliente + " adicionado à lista de espera (" + listaEspera.size() + " na fila).");
                }
            }
            

            String resposta = criarRespostaJson(mensagemJson);
            
            return resposta;
            
        } catch (Exception e) {
            System.err.println("Erro ao processar mensagem: " + e.getMessage());
            return "Erro ao processar mensagem";
        }
    }
    
    private int extrairClockDamensagem(String mensagemJson) {
        try {

            String[] partes = mensagemJson.split("\",\"");
            for (String parte : partes) {
                if (parte.contains("clock")) {
                    String[] clockParte = parte.split(":");
                    if (clockParte.length > 1) {
                        String clockStr = clockParte[1].replaceAll("[^0-9]", "");
                        return Integer.parseInt(clockStr);
                    }
                }
            }
        } catch (Exception e) {
            System.err.println("Erro ao extrair clock: " + e.getMessage());
        }
        return 0;
    }
    
    private Mensagem jsonParaMensagem(String mensagemJson) {
        try {

            String usuarioDestino = extrairCampoJson(mensagemJson, "usuarioDestino");
            String usuarioRemetente = extrairCampoJson(mensagemJson, "usuarioRemetente");
            int clock = extrairClockDamensagem(mensagemJson);
            String tipoStr = extrairCampoJson(mensagemJson, "tipo");
            String conteudo = extrairCampoJson(mensagemJson, "conteudo");
            
            TipoMensagem tipo = TipoMensagem.valueOf(tipoStr);
            

            if (tipo == TipoMensagem.RELATORIO) {
                Relatorio relatorio = extrairRelatorioDoJson(mensagemJson);
                return new Mensagem(usuarioDestino, usuarioRemetente, clock, tipo, conteudo, relatorio);
            } else {
                return new Mensagem(usuarioDestino, usuarioRemetente, clock, tipo, conteudo);
            }
            
        } catch (Exception e) {
            System.err.println("Erro ao converter JSON para Mensagem: " + e.getMessage());
            return null;
        }
    }
    
    private Relatorio extrairRelatorioDoJson(String mensagemJson) {
        try {

            String buscaRelatorio = "\"relatorio\":";
            int inicioRelatorio = mensagemJson.indexOf(buscaRelatorio);
            if (inicioRelatorio != -1) {
                inicioRelatorio += buscaRelatorio.length();
                

                int contadorChaves = 0;
                int inicioObjeto = mensagemJson.indexOf("{", inicioRelatorio);
                int fimObjeto = inicioObjeto;
                
                for (int i = inicioObjeto; i < mensagemJson.length(); i++) {
                    char c = mensagemJson.charAt(i);
                    if (c == '{') contadorChaves++;
                    else if (c == '}') {
                        contadorChaves--;
                        if (contadorChaves == 0) {
                            fimObjeto = i;
                            break;
                        }
                    }
                }
                
                String relatorioJson = mensagemJson.substring(inicioObjeto, fimObjeto + 1);
                

                String horarioInicio = extrairCampoJsonRelatorio(relatorioJson, "horarioInicio");
                String horarioTermino = extrairCampoJsonRelatorio(relatorioJson, "horarioTermino");
                int quantidadeVendas = extrairCampoNumericoJson(relatorioJson, "quantidadeVendas");
                double valorVendas = extrairCampoDecimalJson(relatorioJson, "valorVendas");
                
                return new Relatorio(horarioInicio, horarioTermino, quantidadeVendas, valorVendas);
            }
        } catch (Exception e) {
            System.err.println("Erro ao extrair relatório do JSON: " + e.getMessage());
        }
        return null;
    }
    
    private String extrairCampoJsonRelatorio(String json, String campo) {
        try {
            String busca = "\"" + campo + "\":\"";
            int inicio = json.indexOf(busca);
            if (inicio != -1) {
                inicio += busca.length();
                int fim = json.indexOf("\"", inicio);
                if (fim != -1) {
                    return json.substring(inicio, fim);
                }
            }
        } catch (Exception e) {
            System.err.println("Erro ao extrair campo " + campo + ": " + e.getMessage());
        }
        return "";
    }
    
    private int extrairCampoNumericoJson(String json, String campo) {
        try {
            String busca = "\"" + campo + "\":";
            int inicio = json.indexOf(busca);
            if (inicio != -1) {
                inicio += busca.length();
                int fim = json.indexOf(",", inicio);
                if (fim == -1) fim = json.indexOf("}", inicio);
                if (fim != -1) {
                    String valor = json.substring(inicio, fim).trim();
                    return Integer.parseInt(valor);
                }
            }
        } catch (Exception e) {
            System.err.println("Erro ao extrair campo numérico " + campo + ": " + e.getMessage());
        }
        return 0;
    }
    
    private double extrairCampoDecimalJson(String json, String campo) {
        try {
            String busca = "\"" + campo + "\":";
            int inicio = json.indexOf(busca);
            if (inicio != -1) {
                inicio += busca.length();
                int fim = json.indexOf(",", inicio);
                if (fim == -1) fim = json.indexOf("}", inicio);
                if (fim != -1) {
                    String valor = json.substring(inicio, fim).trim();
                    return Double.parseDouble(valor);
                }
            }
        } catch (Exception e) {
            System.err.println("Erro ao extrair campo decimal " + campo + ": " + e.getMessage());
        }
        return 0.0;
    }
    
    private String extrairCampoJson(String json, String campo) {
        try {
            String busca = "\"" + campo + "\":\"";
            int inicio = json.indexOf(busca);
            if (inicio != -1) {
                inicio += busca.length();
                int fim = json.indexOf("\"", inicio);
                if (fim != -1) {
                    return json.substring(inicio, fim);
                }
            }
        } catch (Exception e) {
            System.err.println("Erro ao extrair campo " + campo + ": " + e.getMessage());
        }
        return "";
    }
    
    private String criarRespostaJson(String mensagemOriginal) {
        synchronized (this) {
            clockLamport++;
        }
        
        return String.format(
            "{\"usuarioDestino\":\"cliente\",\"usuarioRemetente\":\"coordenador\",\"clock\":%d,\"tipo\":\"RESPOSTA\",\"conteudo\":\"Mensagem processada com sucesso\"}",
            clockLamport
        );
    }
    
    public void parar() {
        ativo = false;
        
        try {
            if (serverSocket != null && !serverSocket.isClosed()) {
                serverSocket.close();
            }
        } catch (IOException e) {
            System.err.println("Erro ao fechar server socket: " + e.getMessage());
        }
        
        if (multicastManager != null) {
            multicastManager.parar();
        }
        
        if (executor != null) {
            executor.shutdown();
        }
        
        System.out.println("Coordenador parado.");
    }
    
    public int getPortaSocket() {
        return PORTA_SOCKET;
    }
    
    public boolean isAtivo() {
        return ativo;
    }
    
    private void exibirMenu() {
        Scanner scanner = new Scanner(System.in);
        
        while (ativo) {
            try {
                System.out.println("\n=== MENU DO COORDENADOR ===");
                System.out.println("1. Visualizar mensagens recebidas");
                System.out.println("2. Criar arquivo crítico");
                System.out.println("3. Visualizar arquivo crítico");
                System.out.println("4. Visualizar quantidade total de itens vendidos");
                System.out.println("5. Visualizar valor total em dinheiro");
                System.out.println("6. Executar próximo da lista de espera de relatórios");
                System.out.println("7. Mostrar lista de solicitantes");
                System.out.println("8. Salvar Checkpoint");
                System.out.println("9. Restaurar do Último Checkpoint");
                System.out.println("10. Sair");
                System.out.print("Escolha uma opção: ");
                
                String opcao = scanner.nextLine();
                
                switch (opcao) {
                    case "1":
                        visualizarMensagens();
                        break;
                    case "2":
                        criarArquivoCritico(scanner);
                        break;
                    case "3":
                        visualizarArquivoCritico();
                        break;
                    case "4":
                        visualizarQuantidadeTotalItens();
                        break;
                    case "5":
                        visualizarValorTotalDinheiro();
                        break;
                    case "6":
                        executarListaEspera();
                        break;
                    case "7":
                        mostrarListaSolicitantes();
                        break;
                    case "8":
                        salvarCheckpoint();
                        break;
                    case "9":
                        restaurarUltimoCheckpoint();
                        break;
                    case "10":
                        System.out.println("Encerrando coordenador...");
                        parar();
                        return;
                    default:
                        System.out.println("Opção inválida! Tente novamente.");
                }
                
                Thread.sleep(1000);
                
            } catch (Exception e) {
                System.err.println("Erro no menu: " + e.getMessage());
            }
        }
        
        scanner.close();
    }
    
    private void visualizarMensagens() {
        System.out.println("\n=== MENSAGENS RECEBIDAS ===");
        
        if (mensagensRecebidas.isEmpty()) {
            System.out.println("Nenhuma mensagem recebida ainda.");
            return;
        }
        
        System.out.println("Total de mensagens: " + mensagensRecebidas.size());
        System.out.println();
        
        for (int i = 0; i < mensagensRecebidas.size(); i++) {
            Mensagem msg = mensagensRecebidas.get(i);
            System.out.printf("[%d] %s\n", i + 1, msg.toString());
        }
    }
    
    private void criarArquivoCritico(Scanner scanner) {
        try {
            System.out.println("\n=== CRIAR ARQUIVO CRÍTICO ===");
            

            String nomeArquivo = "relatorio_vendas_quiosques.json";
            File arquivo = new File(nomeArquivo);
            
            if (arquivo.exists()) {
                System.out.println("ERRO: Já existe um relatório criado. Não é possível criar outro.");
                System.out.println("Use a opção 'Visualizar arquivo crítico' para ver o relatório existente.");
                return;
            }
            
            System.out.print("Digite o título: ");
            String titulo = scanner.nextLine();
            
            System.out.print("Digite a descrição: ");
            String descricao = scanner.nextLine();
            

            LocalDateTime agora = LocalDateTime.now();
            DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
            String horarioCriacao = agora.format(formatter);
            
            StringBuilder jsonBuilder = new StringBuilder();
            jsonBuilder.append("{\n");
            jsonBuilder.append("  \"cabecalho\": {\n");
            jsonBuilder.append(String.format("    \"horarioCriacao\": \"%s\",\n", horarioCriacao));
            jsonBuilder.append(String.format("    \"titulo\": \"%s\",\n", titulo));
            jsonBuilder.append(String.format("    \"descricao\": \"%s\"\n", descricao));
            jsonBuilder.append("  },\n");
            

            jsonBuilder.append("  \"relatorios\": [\n");
            
            boolean primeiroRelatorio = true;
            for (Mensagem msg : mensagensRecebidas) {
                if (msg.getTipo() == TipoMensagem.RELATORIO && msg.getRelatorio() != null) {
                    if (!primeiroRelatorio) {
                        jsonBuilder.append(",\n");
                    }
                    
                    Relatorio relatorio = msg.getRelatorio();
                    String tituloRelatorio = String.format("Relatório enviado pelo '%s'", msg.getUsuarioRemetente());
                    
                    jsonBuilder.append("    {\n");
                    jsonBuilder.append(String.format("      \"titulo\": \"%s\",\n", tituloRelatorio));
                    jsonBuilder.append(String.format("      \"horarioInicio\": \"%s\",\n", relatorio.getHorarioInicio()));
                    jsonBuilder.append(String.format("      \"horarioTermino\": \"%s\",\n", relatorio.getHorarioTermino()));
                    jsonBuilder.append(String.format("      \"quantidadeVendas\": %d,\n", relatorio.getQuantidadeVendas()));
                    jsonBuilder.append(String.format(Locale.US, "      \"valorVendas\": %.2f\n", relatorio.getValorVendas()));
                    jsonBuilder.append("    }");
                    
                    primeiroRelatorio = false;
                }
            }
            
            jsonBuilder.append("\n  ]\n}");
            

            try (FileWriter writer = new FileWriter(nomeArquivo)) {
                writer.write(jsonBuilder.toString());
                System.out.println("Arquivo crítico criado com sucesso: " + nomeArquivo);
            }
            

            enviarRelatorioViaMulticast(jsonBuilder.toString());
            
        } catch (Exception e) {
            System.err.println("Erro ao criar arquivo crítico: " + e.getMessage());
        }
    }
    
    private void adicionarRelatorioAoArquivo(Mensagem mensagem) {
        try {
            String nomeArquivo = "relatorio_vendas_quiosques.json";
            File arquivo = new File(nomeArquivo);
            
            if (!arquivo.exists()) {
                System.out.println("Arquivo de relatório não existe. Criando automaticamente...");
                criarArquivoRelatorioAutomatico();
            }
            

            StringBuilder conteudoAtual = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new FileReader(arquivo))) {
                String linha;
                while ((linha = reader.readLine()) != null) {
                    conteudoAtual.append(linha).append("\n");
                }
            }
            
            String jsonAtual = conteudoAtual.toString().trim();
            

            if (jsonAtual.endsWith("}")) {
                jsonAtual = jsonAtual.substring(0, jsonAtual.lastIndexOf("\n  ]\n}"));
            }
            

            boolean temRelatorios = false;
            String buscaRelatorios = "\"relatorios\": [";
            int posicaoRelatorios = jsonAtual.indexOf(buscaRelatorios);
            if (posicaoRelatorios != -1) {
                int inicioConteudo = posicaoRelatorios + buscaRelatorios.length();
                String conteudoAposArray = jsonAtual.substring(inicioConteudo).trim();

                temRelatorios = !conteudoAposArray.startsWith("\n");
            }
            

            if (temRelatorios) {
                jsonAtual += ",\n";
            }
            

            Relatorio relatorio = mensagem.getRelatorio();
            String tituloRelatorio = String.format("Relatório enviado pelo '%s'", mensagem.getUsuarioRemetente());
            
            jsonAtual += "    {\n";
            jsonAtual += String.format("      \"titulo\": \"%s\",\n", tituloRelatorio);
            jsonAtual += String.format("      \"horarioInicio\": \"%s\",\n", relatorio.getHorarioInicio());
            jsonAtual += String.format("      \"horarioTermino\": \"%s\",\n", relatorio.getHorarioTermino());
            jsonAtual += String.format("      \"quantidadeVendas\": %d,\n", relatorio.getQuantidadeVendas());
            jsonAtual += String.format(Locale.US, "      \"valorVendas\": %.2f\n", relatorio.getValorVendas());
            jsonAtual += "    }";
            

            jsonAtual += "\n  ]\n}";
            

            try (FileWriter writer = new FileWriter(arquivo)) {
                writer.write(jsonAtual);
                System.out.println("Relatório adicionado ao arquivo: " + nomeArquivo);
            }
            

            enviarRelatorioViaMulticast(jsonAtual);
            
        } catch (Exception e) {
            System.err.println("Erro ao adicionar relatório ao arquivo: " + e.getMessage());
        }
    }
    
    private void criarArquivoRelatorioAutomatico() {
        try {
            String nomeArquivo = "relatorio_vendas_quiosques.json";
            LocalDateTime agora = LocalDateTime.now();
            DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
            String horarioCriacao = agora.format(formatter);
            
            String jsonContent = String.format(
                "{\n" +
                "  \"cabecalho\": {\n" +
                "    \"horarioCriacao\": \"%s\",\n" +
                "    \"titulo\": \"Relatório de Vendas dos Quiosques\",\n" +
                "    \"descricao\": \"Arquivo criado automaticamente\"\n" +
                "  },\n" +
                "  \"relatorios\": [\n" +
                "  ]\n}",
                horarioCriacao
            );
            
            try (FileWriter writer = new FileWriter(nomeArquivo)) {
                writer.write(jsonContent);
                System.out.println("Arquivo de relatório criado automaticamente: " + nomeArquivo);
            }
            

            enviarRelatorioViaMulticast(jsonContent);
            
        } catch (Exception e) {
            System.err.println("Erro ao criar arquivo automático: " + e.getMessage());
        }
    }

    private void visualizarArquivoCritico() {
        try {
            System.out.println("\n=== VISUALIZAR ARQUIVO CRÍTICO ===");
            
            String nomeArquivo = "relatorio_vendas_quiosques.json";
            File arquivo = new File(nomeArquivo);
            
            if (!arquivo.exists()) {
                System.out.println("Nenhum relatório encontrado.");
                System.out.println("Use a opção 'Criar arquivo crítico' para criar um novo relatório.");
                return;
            }
            
            System.out.println("Conteúdo do relatório: " + nomeArquivo);
            System.out.println("=" + "=".repeat(50));
            
            try (BufferedReader reader = new BufferedReader(new FileReader(arquivo))) {
                String linha;
                while ((linha = reader.readLine()) != null) {
                    System.out.println(linha);
                }
            }
            
        } catch (Exception e) {
            System.err.println("Erro ao visualizar arquivo crítico: " + e.getMessage());
        }
    }
    
    private void visualizarQuantidadeTotalItens() {
        try {
            System.out.println("\n=== QUANTIDADE TOTAL DE ITENS VENDIDOS ===");
            
            String nomeArquivo = "relatorio_vendas_quiosques.json";
            File arquivo = new File(nomeArquivo);
            
            if (!arquivo.exists()) {
                System.out.println("Nenhum relatório encontrado.");
                System.out.println("Use a opção 'Criar arquivo crítico' para criar um novo relatório.");
                return;
            }
            
            int quantidadeTotal = calcularQuantidadeTotalItens();
            
            System.out.println("Quantidade total de itens vendidos: " + quantidadeTotal);
            
        } catch (Exception e) {
            System.err.println("Erro ao calcular quantidade total de itens: " + e.getMessage());
        }
    }
    
    private void visualizarValorTotalDinheiro() {
        try {
            System.out.println("\n=== VALOR TOTAL EM DINHEIRO ===");
            
            String nomeArquivo = "relatorio_vendas_quiosques.json";
            File arquivo = new File(nomeArquivo);
            
            if (!arquivo.exists()) {
                System.out.println("Nenhum relatório encontrado.");
                System.out.println("Use a opção 'Criar arquivo crítico' para criar um novo relatório.");
                return;
            }
            
            double valorTotal = calcularValorTotalDinheiro();
            
            System.out.printf("Valor total em dinheiro: R$ %.2f\n", valorTotal);
            
        } catch (Exception e) {
            System.err.println("Erro ao calcular valor total em dinheiro: " + e.getMessage());
        }
    }
    
    private int calcularQuantidadeTotalItens() {
        int quantidadeTotal = 0;
        
        try {
            String nomeArquivo = "relatorio_vendas_quiosques.json";
            File arquivo = new File(nomeArquivo);
            
            if (!arquivo.exists()) {
                return 0;
            }
            
            StringBuilder conteudo = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new FileReader(arquivo))) {
                String linha;
                while ((linha = reader.readLine()) != null) {
                    conteudo.append(linha);
                }
            }
            
            String jsonCompleto = conteudo.toString();
            

            String busca = "\"quantidadeVendas\":";
            int indice = 0;
            
            while ((indice = jsonCompleto.indexOf(busca, indice)) != -1) {
                indice += busca.length();
                

                int fimValor = jsonCompleto.indexOf(",", indice);
                if (fimValor == -1) {
                    fimValor = jsonCompleto.indexOf("\n", indice);
                }
                if (fimValor == -1) {
                    fimValor = jsonCompleto.indexOf("}", indice);
                }
                
                if (fimValor != -1) {
                    String valorStr = jsonCompleto.substring(indice, fimValor).trim();
                    try {
                        int quantidade = Integer.parseInt(valorStr);
                        quantidadeTotal += quantidade;
                    } catch (NumberFormatException e) {
                        System.err.println("Erro ao converter quantidade: " + valorStr);
                    }
                }
            }
            
        } catch (Exception e) {
            System.err.println("Erro ao calcular quantidade total: " + e.getMessage());
        }
        
        return quantidadeTotal;
    }
    
    private double calcularValorTotalDinheiro() {
        double valorTotal = 0.0;
        
        try {
            String nomeArquivo = "relatorio_vendas_quiosques.json";
            File arquivo = new File(nomeArquivo);
            
            if (!arquivo.exists()) {
                return 0.0;
            }
            
            StringBuilder conteudo = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new FileReader(arquivo))) {
                String linha;
                while ((linha = reader.readLine()) != null) {
                    conteudo.append(linha);
                }
            }
            
            String jsonCompleto = conteudo.toString();
            

            String busca = "\"valorVendas\":";
            int indice = 0;
            
            while ((indice = jsonCompleto.indexOf(busca, indice)) != -1) {
                indice += busca.length();
                

                int fimValor = jsonCompleto.indexOf("\n", indice);
                if (fimValor == -1) {
                    fimValor = jsonCompleto.indexOf("}", indice);
                }
                
                if (fimValor != -1) {
                    String valorStr = jsonCompleto.substring(indice, fimValor).trim();
                    try {
    
                        valorStr = valorStr.replace(",", ".");
                        double valor = Double.parseDouble(valorStr);
                        valorTotal += valor;
                    } catch (NumberFormatException e) {
                        System.err.println("Erro ao converter valor: " + valorStr);
                    }
                }
            }
            
        } catch (Exception e) {
            System.err.println("Erro ao calcular valor total: " + e.getMessage());
        }
        
        return valorTotal;
    }
    
    private void executarListaEspera() {
        System.out.println("\n=== EXECUTAR PRÓXIMO DA LISTA DE ESPERA ===");
        

        if (clienteAguardandoRelatorio != null) {
            System.out.println("Já está aguardando relatório do cliente: " + clienteAguardandoRelatorio);
            return;
        }
        
        if (listaEspera.isEmpty()) {
            System.out.println("Lista de espera está vazia.");
            return;
        }
        

        String proximoCliente = listaEspera.peek();
        if (proximoCliente != null) {
            System.out.println("Processando cliente: " + proximoCliente + " (" + listaEspera.size() + " na fila)");
            

            try {
                clockLamport++;
                Mensagem mensagem = new Mensagem(proximoCliente, "Coordenador", clockLamport, TipoMensagem.SUA_VEZ_RELATORIO, "É sua vez de enviar o relatório");
                

                ClienteConectado cliente = clientesConectados.get(proximoCliente);
                
                if (cliente != null && cliente.getWriter() != null) {
                    String json = mensagemParaJson(mensagem);
                    cliente.getWriter().println(json);
                    cliente.getWriter().flush();
                    

                    clienteAguardandoRelatorio = proximoCliente;
                    
                    System.out.println("Solicitação enviada para " + proximoCliente + ". Aguardando relatório...");
                } else {
                    System.out.println("Cliente " + proximoCliente + " desconectado. Removendo da lista.");
                    listaEspera.poll();
                }
                
            } catch (Exception e) {
                System.err.println("Erro ao notificar cliente " + proximoCliente + ": " + e.getMessage());
            }
        }
    }
    
    private void mostrarListaSolicitantes() {
        System.out.println("\n=== LISTA DE SOLICITANTES ===");
        
        if (listaEspera.isEmpty()) {
            System.out.println("[INFO] Nenhum cliente na lista de espera.");
            System.out.println("[STATUS] Lista de espera está vazia.");
            return;
        }
        
        System.out.println("[INFO] Total de clientes na lista de espera: " + listaEspera.size());
        System.out.println("[LISTA] Ordem de atendimento:");
        
        int posicao = 1;
        for (String cliente : listaEspera) {
            System.out.println("  " + posicao + ". " + cliente);
            

            ClienteConectado clienteConectado = clientesConectados.get(cliente);
            if (clienteConectado != null && clienteConectado.getWriter() != null) {
                System.out.println("     [STATUS] Conectado ✓");
            } else {
                System.out.println("     [STATUS] Desconectado ✗");
            }
            
            posicao++;
        }
        
        System.out.println("\n[INFO] Use a opção 'Executar próximo da lista de espera' para processar o próximo cliente.");
        System.out.println("[DICA] O próximo cliente a ser atendido é: " + listaEspera.peek());
    }
    
    public static void main(String[] args) {
        Coordenador coordenador = new Coordenador(9000);
        
        Runtime.getRuntime().addShutdownHook(new Thread(coordenador::parar));
        
        coordenador.iniciar();
        

        Thread menuThread = new Thread(() -> coordenador.exibirMenu());
        menuThread.setDaemon(false);
        menuThread.start();
        
        try {
            menuThread.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
    
    private String mensagemParaJson(Mensagem mensagem) {
        try {
            StringBuilder json = new StringBuilder();
            json.append("{");
            json.append("\"usuarioDestino\":\"").append(mensagem.getUsuarioDestino()).append("\",");
            json.append("\"usuarioRemetente\":\"").append(mensagem.getUsuarioRemetente()).append("\",");
            json.append("\"clock\":").append(mensagem.getClock()).append(",");
            json.append("\"tipo\":\"").append(mensagem.getTipo().name()).append("\",");
            json.append("\"conteudo\":\"").append(mensagem.getConteudo()).append("\"");
            

            if (mensagem.getTipo() == TipoMensagem.RELATORIO && mensagem.getRelatorio() != null) {
                Relatorio relatorio = mensagem.getRelatorio();
                json.append(",\"relatorio\":{");
                json.append("\"horarioInicio\":\"").append(relatorio.getHorarioInicio()).append("\",");
                json.append("\"horarioTermino\":\"").append(relatorio.getHorarioTermino()).append("\",");
                json.append("\"quantidadeVendas\":").append(relatorio.getQuantidadeVendas()).append(",");
                json.append(String.format(Locale.US, "\"valorVendas\":%.2f", relatorio.getValorVendas()));
                json.append("}");
            }
            
            json.append("}");
            return json.toString();
            
        } catch (Exception e) {
            System.err.println("Erro ao converter mensagem para JSON: " + e.getMessage());
            return "";
        }
    }
    
    private void enviarRelatorioViaMulticast(String relatorioJson) {
         try {
             if (multicastManager != null) {
                 multicastManager.enviarRelatorio(relatorioJson);
                 System.out.println("Relatório enviado via multicast para todos os clientes");
             }
         } catch (Exception e) {
             System.err.println("Erro ao enviar relatório via multicast: " + e.getMessage());
         }
     }

    private void salvarCheckpoint() {
        try {
            System.out.println("\n=== SALVAR CHECKPOINT ===");
            
            String nomeArquivoOriginal = "relatorio_vendas_quiosques.json";
            File arquivoOriginal = new File(nomeArquivoOriginal);
            
            if (!arquivoOriginal.exists()) {
                System.out.println("ERRO: Arquivo de relatório não existe. Não é possível criar checkpoint.");
                return;
            }
            

            LocalDateTime agora = LocalDateTime.now();
            DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");
            String timestamp = agora.format(formatter);
            String nomeCheckpoint = String.format("checkpoint_%s_%d.json", timestamp, clockLamport);
            

            StringBuilder conteudo = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new FileReader(arquivoOriginal))) {
                String linha;
                while ((linha = reader.readLine()) != null) {
                    conteudo.append(linha).append("\n");
                }
            }
            

            try (FileWriter writer = new FileWriter(nomeCheckpoint)) {
                writer.write(conteudo.toString());
                System.out.println("Checkpoint salvo com sucesso: " + nomeCheckpoint);
                System.out.println("Clock do Lamport no momento do checkpoint: " + clockLamport);
            }
            
        } catch (Exception e) {
            System.err.println("Erro ao salvar checkpoint: " + e.getMessage());
        }
    }
    
    private void restaurarUltimoCheckpoint() {
        try {
            System.out.println("\n=== RESTAURAR DO ÚLTIMO CHECKPOINT ===");
            

            File checkpointMaisRecente = encontrarCheckpointMaisRecente();
            
            if (checkpointMaisRecente == null) {
                System.out.println("ERRO: Nenhum checkpoint encontrado.");
                return;
            }
            
            System.out.println("Checkpoint encontrado: " + checkpointMaisRecente.getName());
            System.out.print("Deseja realmente restaurar do checkpoint? (s/n): ");
            
            Scanner scanner = new Scanner(System.in);
            String confirmacao = scanner.nextLine().toLowerCase();
            
            if (!confirmacao.equals("s") && !confirmacao.equals("sim")) {
                System.out.println("Operação cancelada.");
                return;
            }
            

            StringBuilder conteudoCheckpoint = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new FileReader(checkpointMaisRecente))) {
                String linha;
                while ((linha = reader.readLine()) != null) {
                    conteudoCheckpoint.append(linha).append("\n");
                }
            }
            

            String nomeArquivoOriginal = "relatorio_vendas_quiosques.json";
            try (FileWriter writer = new FileWriter(nomeArquivoOriginal)) {
                writer.write(conteudoCheckpoint.toString());
                System.out.println("Arquivo original restaurado do checkpoint: " + checkpointMaisRecente.getName());
            }
            

            enviarRelatorioViaMulticast(conteudoCheckpoint.toString().trim());
            System.out.println("Relatório restaurado enviado para todos os clientes via multicast.");
            
        } catch (Exception e) {
            System.err.println("Erro ao restaurar checkpoint: " + e.getMessage());
        }
    }
    
    private File encontrarCheckpointMaisRecente() {
        try {
            File diretorioAtual = new File(".");
            File[] arquivos = diretorioAtual.listFiles((dir, nome) -> 
                nome.startsWith("checkpoint_") && nome.endsWith(".json")
            );
            
            if (arquivos == null || arquivos.length == 0) {
                return null;
            }
            

            File maisRecente = arquivos[0];
            for (File arquivo : arquivos) {
                if (arquivo.lastModified() > maisRecente.lastModified()) {
                    maisRecente = arquivo;
                }
            }
            
            return maisRecente;
            
        } catch (Exception e) {
            System.err.println("Erro ao buscar checkpoints: " + e.getMessage());
            return null;
        }
    }
}