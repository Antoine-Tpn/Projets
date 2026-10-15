DROP TABLE IF EXISTS Sports;
Create TABLE Sports (
    Sports_id INTEGER PRIMARY KEY,
    Nom VARCHAR(20),
    Categorie VARCHAR(20));

DROP TABLE IF EXISTS Sportifs;
Create TABLE Sportifs (
    Sportif_id INTEGER PRIMARY KEY,
    Nom VARCHAR(20),
    Prenom VARCHAR(20),
    Date_de_naissance DATE,
    Sports_id INTEGER,
    --FOREIGN KEY (Sports_id) REFERENCES Sports,
    Sexe VARCHAR(20),
    Pays VARCHAR(20));

DROP TABLE IF EXISTS Classements;
create Table Classements (
    Sportif_id INTEGER,
    --FOREIGN KEY (Sportif_id) REFERENCES Sportifs,
    Classements INTEGER);

DROP TABLE IF EXISTS Stade;
Create TABLE Stade (
    Stade_id INTEGER PRIMARY KEY,
    Nom VARCHAR(20),
    Ville VARCHAR(20));

DROP TABLE IF EXISTS Matches;
Create Table Matches (
    Matche_id integer PRIMARY KEY,
    Joueur_1_id integer,
    --FOREIGN KEY (Joueur_1_id) REFERENCES Sportifs,
    Joueur_2_id integer,
    --FOREIGN KEY (Joueur_2_id) REFERENCES Sportifs,
    Date_du_combat DATE,
    Stade_id integer,
    --FOREIGN KEY (Stade_id) REFERENCES Sportifs,
    Gagnant_id integer
    --FOREIGN KEY (Gagnant_id) REFERENCES Sportifs
    );    
    
    
