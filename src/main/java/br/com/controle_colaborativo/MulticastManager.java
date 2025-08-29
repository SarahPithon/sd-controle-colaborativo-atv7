package br.com.controle_colaborativo;

import java.io.*;
import java.net.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MulticastManager {
    private static final String MULTICAST_ADDRESS = "224.0.0.1";
    private static final int MULTICAST_PORT = 9001;
    
    private MulticastSocket socket;
    private InetAddress group;
    private boolean isRunning;
    private ExecutorService executor;
    
    public MulticastManager() {
        this.isRunning = false;
        this.executor = Executors.newSingleThreadExecutor();
    }
    
    public boolean inicializar() {
        try {
            socket = new MulticastSocket(MULTICAST_PORT);
            group = InetAddress.getByName(MULTICAST_ADDRESS);
            socket.joinGroup(group);
            isRunning = true;
            System.out.println("MulticastManager inicializado no endereço " + MULTICAST_ADDRESS + ":" + MULTICAST_PORT);
            return true;
        } catch (IOException e) {
            System.err.println("Erro ao inicializar MulticastManager: " + e.getMessage());
            return false;
        }
    }
    
    public void enviarRelatorio(String relatorioJson) {
        if (!isRunning) {
            System.err.println("MulticastManager não está inicializado");
            return;
        }
        
        try {
            byte[] buffer = relatorioJson.getBytes();
            DatagramPacket packet = new DatagramPacket(buffer, buffer.length, group, MULTICAST_PORT);
            socket.send(packet);
            System.out.println("Relatório enviado via multicast");
        } catch (IOException e) {
            System.err.println("Erro ao enviar relatório via multicast: " + e.getMessage());
        }
    }
    
    public void iniciarEscuta(RelatorioListener listener) {
        if (!isRunning) {
            System.err.println("MulticastManager não está inicializado");
            return;
        }
        
        executor.submit(() -> {
            byte[] buffer = new byte[8192]; 
            
            while (isRunning) {
                try {
                    DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                    socket.receive(packet);
                    
                    String relatorioJson = new String(packet.getData(), 0, packet.getLength());
                    listener.onRelatorioRecebido(relatorioJson);
                    
                } catch (IOException e) {
                    if (isRunning) {
                        System.err.println("Erro ao receber dados multicast: " + e.getMessage());
                    }
                }
            }
        });
    }
    
    public void parar() {
        isRunning = false;
        
        if (socket != null) {
            try {
                socket.leaveGroup(group);
                socket.close();
            } catch (IOException e) {
                System.err.println("Erro ao fechar socket multicast: " + e.getMessage());
            }
        }
        
        if (executor != null) {
            executor.shutdown();
        }
        
        System.out.println("MulticastManager parado");
    }
    
    public boolean isRunning() {
        return isRunning;
    }
    
    public interface RelatorioListener {
        void onRelatorioRecebido(String relatorioJson);
    }
}