PRAGMA foreign_keys = OFF;
BEGIN IMMEDIATE;

CREATE TABLE contas_com_email_opcional (
    id INTEGER PRIMARY KEY,
    tipo TEXT NOT NULL CHECK (tipo IN ('DOADOR', 'BENEFICIARIO')),
    nome_completo TEXT NOT NULL,
    email TEXT,
    telefone TEXT NOT NULL,
    logradouro TEXT NOT NULL,
    numero TEXT NOT NULL,
    complemento TEXT NOT NULL DEFAULT '',
    bairro TEXT NOT NULL,
    cep TEXT NOT NULL,
    municipio TEXT NOT NULL,
    estado TEXT NOT NULL,
    hash_senha TEXT NOT NULL,
    UNIQUE (tipo, email)
);

INSERT INTO contas_com_email_opcional (
    id, tipo, nome_completo, email, telefone, logradouro, numero, complemento, bairro, cep,
    municipio, estado, hash_senha
)
SELECT id, tipo, nome_completo, NULLIF(email, ''), telefone, logradouro, numero, complemento,
       bairro, cep, municipio, estado, hash_senha
FROM contas;

DROP TABLE contas;
ALTER TABLE contas_com_email_opcional RENAME TO contas;

CREATE TEMP TABLE verificar_referencias (violacoes INTEGER CHECK (violacoes = 0));
INSERT INTO verificar_referencias SELECT COUNT(*) FROM pragma_foreign_key_check;
COMMIT;
PRAGMA foreign_keys = ON;
