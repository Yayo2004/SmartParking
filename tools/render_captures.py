"""
Genere des captures d'ecran PNG lisibles (style terminal Windows) a partir des
journaux d'execution REELS sauvegardes dans docs/captures/*.txt.

Principes d'honnetete et de lisibilite :
  - Aucune ligne de sortie n'est inventee ou reformulee : chaque image assemble
    des plages de lignes exactes (1-indexees, inclusives) d'un fichier .txt reel.
  - Lorsque plusieurs plages non contigues sont assemblees (pour masquer les
    repetitions du menu de navigation), une ligne de separation explicite
    "[ ... ... ]" est inseree et la plage exacte est indiquee dans le pied de page.
  - Le retour a la ligne est calcule sur la LARGEUR REELLE EN PIXELS de la police
    Consolas (comme le fait une fenetre de terminal de largeur fixe) : aucune ligne
    n'est jamais tronquee horizontalement.

Usage :
    python tools/render_captures.py
"""

import json
import math
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

RACINE = Path(__file__).resolve().parent.parent
DOSSIER_CAPTURES = RACINE / "docs" / "captures"
POLICE_CHEMIN = r"C:\Windows\Fonts\consola.ttf"

TAILLE_POLICE = 21
TAILLE_TITRE = 18
TAILLE_PIED = 17
INTERLIGNE = 27

COULEUR_FOND = (12, 12, 12)          # #0C0C0C (fond Windows Terminal)
COULEUR_BARRE = (45, 45, 48)         # #2D2D30 (barre de titre)
COULEUR_BORDURE = (63, 63, 70)
COULEUR_TEXTE = (232, 232, 232)      # gris clair console standard
COULEUR_SEP = (150, 180, 220)        # separateur de plages (explicite)
COULEUR_PIED = (170, 170, 170)
COULEUR_TITRE = (240, 240, 240)
COULEUR_ACCENT = (77, 171, 247)

LARGEUR_MAX_TEXTE_PX = 1760          # largeur max utile du texte (environ 110-115 caracteres)
MARGE_X = 24
HAUTEUR_BARRE = 44
MARGE_HAUT = 16
MARGE_BAS = 14
HAUTEUR_PIED = 32

# Chaque entree : nom du PNG sans extension, fichier source .txt,
# liste des plages (debut, fin) en numeros de lignes 1-indexes inclusifs,
# titre de la fenetre de terminal.
PLANCHES = [
    # --- 01 : menu, consultations, filtres Q13 et statistiques (jeu de donnees initial) ---
    ("01a_menu_principal_et_parkings", "01_menu_consultation_stats.txt",
     [(1, 30)],
     'PS C:\\SmartParking> java -cp "out;lib/*" smartparking.app.Main   (option 1 : liste des parkings)', 1440),
    ("01b_places_libres_et_filtres_vehicules", "01_menu_consultation_stats.txt",
     [(43, 55), (76, 97)],
     'PS C:\\SmartParking> java -cp "out;lib/*" smartparking.app.Main   (option 6 : places LIBRE, option 3 : vehicules et filtre Q13)'),
    ("01c_filtre_montant_et_statistiques", "01_menu_consultation_stats.txt",
     [(124, 126), (146, 170)],
     'PS C:\\SmartParking> java -cp "out;lib/*" smartparking.app.Main   (option 7 filtre > 50 DH Q13, option 8 statistiques Q14/Q15)'),

    # --- 02 : entrees / sorties et regles metier ---
    ("02a_entree_inconnue_et_entree_auto_electrique", "02_entrees_sorties_regles_metier.txt",
     [(15, 31), (45, 50), (62, 69)],
     'PS C:\\SmartParking> java -cp "out;lib/*" smartparking.app.Main   (entree : vehicule inconnu, puis affectation auto EV -> E01)'),
    ("02b_double_entree_et_place_hors_service", "02_entrees_sorties_regles_metier.txt",
     [(83, 88), (100, 101), (115, 120), (132, 133)],
     'PS C:\\SmartParking> java -cp "out;lib/*" smartparking.app.Main   (double entree refusee, puis refus place A05 HORS_SERVICE)'),
    ("02c_entree_pmr_autorisee_et_ticket_20min", "02_entrees_sorties_regles_metier.txt",
     [(151, 152), (164, 171), (195, 206)],
     'PS C:\\SmartParking> java -cp "out;lib/*" smartparking.app.Main   (entree autorisee sur PMR P01, puis ticket sortie 20 min = 5 DH)'),
    ("02d_ticket_2h15_et_double_sortie", "02_entrees_sorties_regles_metier.txt",
     [(229, 240), (262, 263)],
     'PS C:\\SmartParking> java -cp "out;lib/*" smartparking.app.Main   (ticket 2 h 15 = 15 DH, puis 2e sortie refusee)'),

    # --- 03 : suite de tests obligatoires T01 - T10 ---
    ("03a_tests_T01_a_T05", "03_tests_T01_T10.txt",
     [(1, 35)],
     'PS C:\\SmartParking> tests.bat   (suite T01 - T10 : compilation puis tests T01 a T05)'),
    ("03b_tests_T06_a_T08", "03_tests_T01_T10.txt",
     [(38, 55)],
     'PS C:\\SmartParking> tests.bat   (suite T01 - T10 : tests T06 a T08)'),
    ("03c_tests_T09_statistiques_et_T10_rollback", "03_tests_T01_T10.txt",
     [(58, 70), (80, 88), (90, 96)],
     'PS C:\\SmartParking> tests.bat   (tests T09 et T10, nettoyage et bilan 10/10 PASSED)'),

    # --- 04 : bonus A threads ---
    ("04_bonus_threads_simulation_complete", "04_bonus_threads.txt",
     [(1, 36)],
     'PS C:\\SmartParking> threads-demo.bat   (Bonus A : 10 threads simultanes pour 2 places libres)'),

    # --- 05 : bonus B demonstration sockets integree ---
    ("05a_bonus_sockets_demo_commandes", "05_bonus_sockets_demo_integree.txt",
     [(4, 6), (12, 49)],
     'PS C:\\SmartParking> sockets-demo.bat   (Bonus B : LIST_PLACES, ENTER, double ENTER, EXIT 135, double EXIT)'),
    ("05b_bonus_sockets_quit_stop_et_synthese", "05_bonus_sockets_demo_integree.txt",
     [(51, 84)],
     'PS C:\\SmartParking> sockets-demo.bat   (Bonus B : commande inconnue, QUIT, STOP, synthese et nettoyage)'),

    # --- 06 : bonus B serveur et clients dans des terminaux separes ---
    ("06a_sockets_deux_terminaux_clients", "06_sockets_deux_terminaux.txt",
     [(1, 5), (47, 62), (65, 69), (86, 106)],
     'PS C:\\SmartParking> client.bat --demo   puis   client.bat --port 5050 "LIST_PLACES 2" "ENTER 7777-G-7 2" ...'),
    ("06b_sockets_arret_stop_et_log_serveur", "06_sockets_deux_terminaux.txt",
     [(109, 120), (123, 147)],
     'Terminal 3 : STOP   |   Terminal 1 (serveur.bat 5050) : journal des connexions et arret propre'),

    # --- 07 : verifications SQL directes ---
    ("07a_sql_tables_et_repartition_places", "07_verification_sql.txt",
     [(6, 13), (19, 24), (30, 49)],
     'mysql> SHOW TABLES; SELECT sur parking et place (jeu de donnees de demonstration)', 1440),
    ("07b_sql_vehicules_sessions_et_recettes", "07_verification_sql.txt",
     [(55, 66), (72, 94)],
     'mysql> Vehicules, coherence sessions ACTIF <-> places OCCUPEE, controle doublons, recettes', 1440),
    ("07c_sql_contraintes_check", "07_verification_sql.txt",
     [(100, 110)],
     'mysql> SELECT CONSTRAINT_NAME, CHECK_CLAUSE FROM information_schema.CHECK_CONSTRAINTS ...', 1980),

    # --- 08 : test complementaire multi-processus (2 JVM) ---
    ("08_concurrence_deux_processus_jvm", "08_concurrence_multiprocessus.txt",
     [(1, 31)],
     '2 processus java.exe independants (Main) lances simultanement sur 1 seule place libre U01'),
]


def charger_lignes(nom_txt: str) -> list[str]:
    chemin = DOSSIER_CAPTURES / nom_txt
    contenu = chemin.read_text(encoding="utf-8-sig")
    return contenu.splitlines()


def decouper_par_largeur(ligne: str, police: ImageFont.FreeTypeFont, largeur_max: int) -> list[str]:
    """Retourne a la ligne comme un terminal (largeur mesuree en pixels)."""
    if not ligne:
        return [""]
    morceaux = []
    reste = ligne
    prefixe = ""
    while reste:
        candidat = prefixe + reste
        if police.getlength(candidat) <= largeur_max:
            morceaux.append(candidat)
            break
        # Recherche binaire du plus grand prefixe qui tient dans la largeur
        bas, haut = 1, len(candidat)
        while bas < haut:
            milieu = (bas + haut + 1) // 2
            if police.getlength(candidat[:milieu]) <= largeur_max:
                bas = milieu
            else:
                haut = milieu - 1
        # Essayer de couper sur un espace proche pour preserver les mots
        coupe = bas
        espace = candidat.rfind(" ", prefixe and len(prefixe) or 0, bas)
        if espace > len(prefixe) + 20:
            coupe = espace
        morceaux.append(candidat[:coupe].rstrip())
        reste = candidat[coupe:].lstrip()
        prefixe = "    "
    return morceaux


def formater_plages(plages: list[tuple[int, int]]) -> str:
    parties = []
    for debut, fin in plages:
        parties.append(f"L{debut}" if debut == fin else f"L{debut}-L{fin}")
    return ", ".join(parties)


def rendre_planche(nom_png: str, nom_txt: str, plages: list[tuple[int, int]],
                   titre: str, largeur_max_px: int, police, police_titre, police_pied) -> dict:
    largeur_max_texte = largeur_max_px - 2 * MARGE_X
    lignes_source = charger_lignes(nom_txt)

    # Assemblage des plages avec separateur explicite entre plages non contigues
    lignes_brutes = []
    types_ligne = []  # ('texte' ou 'separateur')
    for idx, (debut, fin) in enumerate(plages):
        if idx > 0:
            prec_fin = plages[idx - 1][1]
            if debut > prec_fin + 1:
                sep = f"[ ... lignes {prec_fin + 1} a {debut - 1} non reproduites sur cette planche ... ]"
                lignes_brutes.append(sep)
                types_ligne.append("separateur")
        for num in range(debut, fin + 1):
            if not (1 <= num <= len(lignes_source)):
                raise ValueError(f"Plage invalide {debut}-{fin} pour {nom_txt} ({len(lignes_source)} lignes)")
            lignes_brutes.append(lignes_source[num - 1])
            types_ligne.append("texte")

    # Enrobage en pixels (conserve le type separateur sur la 1re ligne)
    lignes_affichees = []
    types_affiches = []
    for ligne, typ in zip(lignes_brutes, types_ligne):
        decoupees = decouper_par_largeur(ligne, police, largeur_max_texte)
        for j, d in enumerate(decoupees):
            lignes_affichees.append(d)
            types_affiches.append("separateur" if (typ == "separateur" and j == 0) else "texte")

    # Dimensions exactes
    largeur_max_reelle = max((police.getlength(l) for l in lignes_affichees), default=100)
    largeur_image = int(max(largeur_max_reelle, police_titre.getlength(titre) * 0.6) + 2 * MARGE_X)
    largeur_image = min(largeur_image, largeur_max_px)

    largeur_pied = int(police_pied.getlength(f"Source reelle : docs/captures/{nom_txt}  ({formater_plages(plages)})") + 2 * MARGE_X)
    largeur_image = max(largeur_image, min(largeur_pied, 2000))

    hauteur_corps = MARGE_HAUT + len(lignes_affichees) * INTERLIGNE + MARGE_BAS
    hauteur_image = HAUTEUR_BARRE + hauteur_corps + HAUTEUR_PIED

    img = Image.new("RGB", (largeur_image, hauteur_image), COULEUR_FOND)
    draw = ImageDraw.Draw(img)

    # Barre de titre style Windows Terminal
    draw.rectangle([0, 0, largeur_image, HAUTEUR_BARRE], fill=COULEUR_BARRE)
    draw.rectangle([0, HAUTEUR_BARRE - 1, largeur_image, HAUTEUR_BARRE], fill=COULEUR_BORDURE)
    draw.rounded_rectangle([14, 11, 36, 33], radius=4, outline=COULEUR_ACCENT, width=2)
    draw.text((19, 14), ">", fill=COULEUR_ACCENT, font=police_titre)
    draw.text((48, 11), titre, fill=COULEUR_TITRE, font=police_titre)

    # Lignes de terminal
    y = HAUTEUR_BARRE + MARGE_HAUT
    for ligne, typ in zip(lignes_affichees, types_affiches):
        couleur = COULEUR_SEP if typ == "separateur" else COULEUR_TEXTE
        if ligne:
            draw.text((MARGE_X, y), ligne, fill=couleur, font=police)
        y += INTERLIGNE

    # Pied de provenance
    y_pied = HAUTEUR_BARRE + hauteur_corps
    draw.rectangle([0, y_pied, largeur_image, hauteur_image], fill=(24, 24, 28))
    draw.line([(0, y_pied), (largeur_image, y_pied)], fill=COULEUR_BORDURE, width=1)
    pied = f"Source reelle : docs/captures/{nom_txt}  (lignes {formater_plages(plages)})"
    draw.text((MARGE_X, y_pied + 7), pied, fill=COULEUR_PIED, font=police_pied)

    # Bordure exterieure fine
    draw.rectangle([0, 0, largeur_image - 1, hauteur_image - 1], outline=COULEUR_BORDURE, width=1)

    chemin_png = DOSSIER_CAPTURES / f"{nom_png}.png"
    img.save(chemin_png, format="PNG", optimize=True)
    return {
        "fichier": f"captures/{nom_png}.png",
        "source_txt": f"captures/{nom_txt}",
        "plages": plages,
        "titre": titre,
        "largeur": largeur_image,
        "hauteur": hauteur_image,
        "nb_lignes_affichees": len(lignes_affichees),
    }


def main() -> None:
    police = ImageFont.truetype(POLICE_CHEMIN, TAILLE_POLICE)
    police_titre = ImageFont.truetype(POLICE_CHEMIN, TAILLE_TITRE)
    police_pied = ImageFont.truetype(POLICE_CHEMIN, TAILLE_PIED)

    manifest = []
    for spec in PLANCHES:
        if len(spec) == 4:
            spec = (*spec, 1440)
        info = rendre_planche(*spec, police, police_titre, police_pied)
        manifest.append(info)
        ratio = info["largeur"] / info["hauteur"]
        print(f"{Path(info['fichier']).name:48s} {info['largeur']:4d}x{info['hauteur']:<4d} "
              f"(ratio {ratio:.2f}, {info['nb_lignes_affichees']} lignes)")

    (DOSSIER_CAPTURES / "manifest.json").write_text(
        json.dumps(manifest, ensure_ascii=False, indent=2), encoding="utf-8"
    )
    print(f"\n{len(manifest)} captures PNG generees + manifest.json.")


if __name__ == "__main__":
    main()
