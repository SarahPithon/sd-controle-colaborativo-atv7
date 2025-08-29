# Sistema Distribuído de Controle Colaborativo

## Visão Geral

Este projeto implementa um sistema distribuído para controle colaborativo de relatórios de vendas entre múltiplos quiosques. O sistema utiliza uma arquitetura cliente-servidor com comunicação híbrida, incorporando algoritmos de exclusão mútua, replicação de dados e mecanismos de tolerância a falhas.

## Arquitetura Implementada

### Componentes Principais

**1. Coordenador Central**

- Atua como servidor principal do sistema
- Gerencia conexões TCP com múltiplos clientes
- Implementa fila de espera para controle de acesso
- Mantém estado global do sistema através de clock de Lamport
- Responsável por checkpoints e recuperação de falhas

**2. Clientes (Quiosques)**

- Representam pontos de venda distribuídos (Cliente1, Cliente2, Cliente3, Cliente4)
- Conectam-se ao coordenador via TCP
- Mantêm cópias locais dos relatórios para redundância
- Implementam escuta multicast para sincronização

**3. Sistema de Comunicação Híbrida**

- **TCP**: Comunicação principal cliente-servidor
- **Multicast UDP**: Distribuição de atualizações de relatórios
- **JSON**: Formato de serialização de mensagens

### Padrões Arquiteturais

- **Centralizado**: Coordenador como ponto central de controle
- **Replicação Passiva**: Clientes mantêm cópias locais dos dados
- **Event-Driven**: Processamento baseado em eventos de mensagens
- **Thread Pool**: Gerenciamento eficiente de conexões concorrentes

## Algoritmo de Exclusão Mútua

### Justificativa da Escolha

O sistema implementa um algoritmo de **exclusão mútua centralizada** baseado em fila de espera (FIFO). Esta escolha foi justificada pelos seguintes fatores:

**Vantagens:**

1. **Simplicidade de Implementação**: Algoritmo direto e de fácil manutenção
2. **Garantia de Fairness**: Ordem FIFO assegura que nenhum cliente seja indefinidamente postergado
3. **Baixa Complexidade de Mensagens**: O(1) mensagens por operação crítica
4. **Detecção Simples de Deadlock**: Centralização facilita monitoramento

**Implementação:**

```java
private Queue<String> listaEspera;
private volatile String clienteAguardandoRelatorio;
```

**Funcionamento:**

1. Cliente solicita entrada na seção crítica via `SOLICITAR_LISTA_ESPERA`
2. Coordenador adiciona cliente à fila de espera
3. Quando recurso fica disponível, coordenador notifica próximo cliente (`SUA_VEZ_RELATORIO`)
4. Cliente executa operação crítica e libera recurso
5. Coordenador processa próximo da fila

**Limitações Consideradas:**

- Ponto único de falha no coordenador
- Gargalo de performance em alta concorrência
- Dependência de conectividade com coordenador

## Estratégia de Replicação e Consistência

### Modelo de Replicação

**Tipo**: Replicação Passiva (Primary-Backup)

- **Primary**: Coordenador mantém estado autoritativo
- **Backups**: Clientes mantêm cópias locais via `RelatorioLocalManager`

### Mecanismo de Consistência

**1. Consistência Eventual**

- Atualizações propagadas via multicast UDP
- Clientes sincronizam cópias locais automaticamente
- Tolerância a partições temporárias de rede

**2. Ordenação de Eventos**

- Clock de Lamport para ordenação causal de mensagens
- Sincronização automática de clocks entre componentes

```java
synchronized (this) {
    clockLamport = Math.max(clockLamport, clockRecebido) + 1;
}
```

**3. Propagação de Atualizações**

- Multicast confiável para distribuição de relatórios
- Armazenamento local com timestamp para versionamento
- Recuperação automática de dados perdidos

### Garantias de Consistência

- **Atomicidade**: Operações de relatório são indivisíveis
- **Durabilidade**: Persistência em arquivos JSON locais
- **Isolamento**: Exclusão mútua garante acesso serializado

## Mecanismo de Checkpoints e Rollback

### Sistema de Checkpoints

**Implementação:**

```java
private void salvarCheckpoint() {
    String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
    String nomeCheckpoint = String.format("checkpoint_%s_%d.json", timestamp, clockLamport);
    // Cópia do estado atual para arquivo de checkpoint
}
```

**Características:**

1. **Checkpoints Automáticos**: Salvos com timestamp e clock de Lamport
2. **Nomenclatura Estruturada**: `checkpoint_YYYYMMDD_HHMMSS_clock.json`
3. **Estado Completo**: Inclui todos os dados de relatórios
4. **Metadados**: Clock de Lamport para ordenação temporal

### Mecanismo de Rollback

**Processo de Recuperação:**

1. Identificação do checkpoint mais recente por timestamp
2. Confirmação manual do administrador
3. Restauração do estado do arquivo principal
4. Propagação via multicast para todos os clientes
5. Sincronização automática das cópias locais

**Garantias:**

- **Atomicidade**: Rollback completo ou nenhuma alteração
- **Consistência**: Estado válido após recuperação
- **Propagação**: Sincronização automática com todos os nós

## Cenários de Falha e Recuperação

### Tipos de Falhas Tratadas

**1. Falha de Cliente**

- **Detecção**: Timeout de conexão TCP
- **Recuperação**: Remoção automática da fila de espera
- **Impacto**: Mínimo - outros clientes continuam operando

**2. Falha de Rede**

- **Detecção**: IOException em operações de socket
- **Recuperação**: Reconexão automática quando possível
- **Tolerância**: Cópias locais mantêm dados durante partições

**3. Falha do Coordenador**

- **Detecção**: Perda de conectividade TCP
- **Recuperação**: Restart manual com restauração de checkpoint
- **Dados**: Preservados em checkpoints e cópias locais

**4. Corrupção de Dados**

- **Detecção**: Validação de formato JSON
- **Recuperação**: Rollback para último checkpoint válido
- **Prevenção**: Múltiplas cópias distribuídas

### Estratégias de Recuperação

**Recuperação Automática:**

- Reconexão de clientes após falhas temporárias
- Sincronização automática via multicast
- Limpeza de recursos órfãos

**Recuperação Manual:**

- Restauração de checkpoints pelo administrador
- Reinicialização coordenada do sistema
- Validação de integridade dos dados

## Análise de Eficiência

### Complexidade de Mensagens

**Por Operação Crítica:**

- Solicitação de acesso: 1 mensagem (cliente → coordenador)
- Concessão de acesso: 1 mensagem (coordenador → cliente)
- Liberação de recurso: 1 mensagem (cliente → coordenador)
- **Total**: 3 mensagens por operação crítica

**Propagação de Atualizações:**

- Multicast para N clientes: 1 mensagem (coordenador → todos)
- **Complexidade**: O(1) independente do número de clientes

### Tempo de Resposta

**Componentes do Latência:**

1. **Rede TCP**: ~1-5ms (LAN típica)
2. **Processamento**: ~1-2ms (parsing JSON + lógica)
3. **I/O Disco**: ~5-10ms (salvamento de arquivos)
4. **Multicast**: ~2-3ms (propagação UDP)

**Tempo Total Estimado**: 10-20ms por operação

### Escalabilidade

**Limitações Identificadas:**

- Coordenador como gargalo central
- Crescimento linear da fila de espera
- Overhead de multicast proporcional ao número de clientes

**Otimizações Implementadas:**

- Thread pool para processamento concorrente
- Estruturas thread-safe (ConcurrentHashMap)
- Processamento assíncrono de I/O

### Métricas de Performance

**Throughput Esperado:**

- ~50-100 operações/segundo (configuração típica)
- Limitado por I/O de disco e latência de rede

**Utilização de Recursos:**

- Memória: ~10-50MB (dependente do histórico)
- CPU: Baixa utilização (<5% em operação normal)
- Rede: ~1-5KB por operação

## Considerações de Implementação

### Tecnologias Utilizadas

- **Java 11**: Linguagem principal
- **Maven**: Gerenciamento de dependências
- **JSON**: Serialização de dados
- **TCP Sockets**: Comunicação principal
- **UDP Multicast**: Distribuição de atualizações
- **Threads**: Processamento concorrente

### Aspectos de Segurança

- Validação de entrada JSON
- Controle de acesso baseado em identificação
- Logs de auditoria para operações críticas
- Isolamento de recursos por cliente

## Conclusão

O sistema implementa uma solução robusta para controle colaborativo distribuído, balanceando simplicidade de implementação com requisitos de confiabilidade e performance. A arquitetura centralizada oferece garantias fortes de consistência, enquanto os mecanismos de replicação e checkpoint asseguram tolerância a falhas. A eficiência do algoritmo de exclusão mútua e a estratégia de comunicação híbrida proporcionam boa performance para cenários de uso típicos.
