CREATE TABLE IF NOT EXISTS contas (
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

CREATE TABLE IF NOT EXISTS contas_whatsapp (
    conversa TEXT PRIMARY KEY NOT NULL,
    conta_id INTEGER NOT NULL UNIQUE REFERENCES contas(id) ON DELETE CASCADE,
    receber_avisos INTEGER NOT NULL CHECK (receber_avisos IN (0, 1))
);

CREATE TABLE IF NOT EXISTS estoque_doador (
    doador_id INTEGER NOT NULL REFERENCES contas(id) ON DELETE CASCADE,
    material TEXT NOT NULL,
    quantidade INTEGER NOT NULL CHECK (quantidade BETWEEN 1 AND 2147483647),
    PRIMARY KEY (doador_id, material)
);

CREATE TABLE IF NOT EXISTS solicitacoes (
    id INTEGER PRIMARY KEY,
    beneficiario_id INTEGER NOT NULL REFERENCES contas(id)
);

CREATE TABLE IF NOT EXISTS itens_solicitacao (
    solicitacao_id INTEGER NOT NULL REFERENCES solicitacoes(id),
    material TEXT NOT NULL,
    quantidade INTEGER NOT NULL CHECK (quantidade BETWEEN 1 AND 2147483647)
);


CREATE TABLE IF NOT EXISTS solicitacoes_whatsapp (
    beneficiario_id INTEGER NOT NULL REFERENCES contas(id),
    confirmacao TEXT NOT NULL,
    solicitacao_id INTEGER NOT NULL UNIQUE REFERENCES solicitacoes(id),
    PRIMARY KEY (beneficiario_id, confirmacao)
);
