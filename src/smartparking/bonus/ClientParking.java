package smartparking.bonus;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

/**
 * Bonus B - Client de sockets TCP (java.net.Socket).
 *
 * Utilisation :
 *   1) Mode interactif : java -cp "out;lib/*" smartparking.bonus.ClientParking [host] [port]
 *      Tapez ensuite vos commandes ligne par ligne (QUIT pour quitter).
 *   2) Mode automatique (demo) :
 *      java -cp "out;lib/*" smartparking.bonus.ClientParking --demo [port]
 *   3) Mode commandes en arguments :
 *      java -cp "out;lib/*" smartparking.bonus.ClientParking --port 5050 "LIST_PLACES" "QUIT"
 */
public class ClientParking {

    /** Reponse complete d'une commande : statut (OK ou ERR) + lignes de contenu. */
    public static class Reponse {
        public final boolean ok;
        public final List<String> lignes = new ArrayList<>();

        Reponse(boolean ok) {
            this.ok = ok;
        }

        @Override
        public String toString() {
            StringBuilder sb = new StringBuilder(ok ? "OK" : "ERR");
            for (String l : lignes) {
                sb.append('\n').append("   ").append(l);
            }
            return sb.toString();
        }
    }

    /**
     * Execute une liste de commandes sur une connexion persistante puis ferme proprement.
     * Affiche chaque echange et retourne les reponses.
     */
    public static List<Reponse> executerCommandes(String host, int port, List<String> commandes) throws IOException {
        List<Reponse> reponses = new ArrayList<>();
        try (Socket socket = new Socket(host, port);
             BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
             PrintWriter out = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true)) {

            socket.setSoTimeout(15000);

            System.out.println("[Client] Connecte au serveur " + host + ":" + port
                    + " (socket local port " + socket.getLocalPort() + ")");
            // Lecture du message d'accueil
            Reponse accueil = lireReponse(in);
            System.out.println("[Serveur -> Client] Message d'accueil :\n" + accueil);

            for (String cmd : commandes) {
                System.out.println("\n[Client -> Serveur] " + cmd);
                out.println(cmd);

                Reponse rep = lireReponse(in);
                reponses.add(rep);
                System.out.println("[Serveur -> Client] (statut=" + (rep.ok ? "OK" : "ERR") + ")\n" + rep);

                if (cmd.trim().equalsIgnoreCase("QUIT") || cmd.trim().equalsIgnoreCase("STOP")) {
                    break;
                }
            }
            System.out.println("\n[Client] Fermeture du socket.");
        }
        return reponses;
    }

    /** Lit jusqu'au marqueur END. Premiere ligne : "OK" ou "ERR ...". */
    private static Reponse lireReponse(BufferedReader in) throws IOException {
        String premiere = in.readLine();
        if (premiere == null) {
            throw new IOException("Connexion fermee par le serveur pendant la lecture de la reponse.");
        }
        boolean ok = premiere.equals("OK");
        Reponse rep = new Reponse(ok);
        if (!ok) {
            // Retire le prefixe "ERR " pour ne garder que le message
            rep.lignes.add(premiere.startsWith("ERR ") ? premiere.substring(4) : premiere);
        }

        String ligne;
        while ((ligne = in.readLine()) != null) {
            if (ligne.equals("END")) {
                return rep;
            }
            rep.lignes.add(ligne);
        }
        throw new IOException("Fin de flux inattendue avant la ligne END.");
    }

    public static void main(String[] args) {
        String host = "127.0.0.1";
        int port = ServeurParking.PORT_PAR_DEFAUT;
        List<String> script = new ArrayList<>();

        int i = 0;
        while (i < args.length) {
            String a = args[i];
            switch (a) {
                case "--demo" -> {
                    if (i + 1 < args.length && args[i + 1].chars().allMatch(Character::isDigit)) {
                        port = Integer.parseInt(args[++i]);
                    }
                    // Demonstration predefinie SANS modification permanente de la base
                    // (pour une demo complete ENTER/EXIT avec nettoyage, lancer DemoSockets)
                    script = List.of(
                            "LIST_PLACES",
                            "LIST_PLACES 1",
                            "ENTER INCONNU-DEMO",
                            "EXIT 4444-D-4",
                            "QUIT"
                    );
                    i++;
                }
                case "--port" -> {
                    port = Integer.parseInt(args[++i]);
                    i++;
                }
                case "--host" -> {
                    host = args[++i];
                    i++;
                }
                default -> {
                    script.add(a);
                    i++;
                }
            }
        }

        try {
            if (!script.isEmpty()) {
                executerCommandes(host, port, script);
                return;
            }

            // Mode interactif : l'utilisateur saisit ses commandes au clavier
            System.out.println("Connexion a " + host + ":" + port + " ...");
            try (Socket socket = new Socket(host, port)) {
                socket.setSoTimeout(0);
                BufferedReader in = new BufferedReader(
                        new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                PrintWriter out = new PrintWriter(
                        new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true);
                Scanner clavier = new Scanner(System.in, StandardCharsets.UTF_8);

                Reponse accueil = lireReponse(in);
                System.out.println("Serveur : " + accueil.lignes);
                System.out.println("Tapez vos commandes (ex: LIST_PLACES, ENTER 4444-D-4, EXIT 4444-D-4, QUIT) :");

                while (true) {
                    System.out.print("client> ");
                    if (!clavier.hasNextLine()) {
                        break;
                    }
                    String cmd = clavier.nextLine().trim();
                    if (cmd.isEmpty()) continue;
                    out.println(cmd);
                    Reponse rep = lireReponse(in);
                    if (rep.ok) {
                        for (String l : rep.lignes) System.out.println("  " + l);
                    } else {
                        for (String l : rep.lignes) System.out.println("  [ERR] " + l);
                    }
                    if (cmd.equalsIgnoreCase("QUIT") || cmd.equalsIgnoreCase("STOP")) {
                        break;
                    }
                }
                System.out.println("Client deconnecte, socket ferme.");
            }
        } catch (IOException e) {
            System.err.println("[Client] Erreur reseau : " + e.getMessage());
            System.err.println("Verifiez que le serveur est lance : server.bat");
            System.exit(1);
        }
    }
}
