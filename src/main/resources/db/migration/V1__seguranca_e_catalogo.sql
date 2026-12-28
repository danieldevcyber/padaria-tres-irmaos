-- A instalação do Flyway cria o schema padaria, separado de public.
SET LOCAL search_path = padaria, pg_catalog;

CREATE TABLE perfil (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nome varchar(50) NOT NULL UNIQUE CHECK (nome IN ('ADMINISTRADOR','OPERADOR')),
    descricao varchar(200),
    ativo boolean NOT NULL DEFAULT true,
    criado_em timestamptz NOT NULL DEFAULT now(),
    criado_por bigint, atualizado_em timestamptz, atualizado_por bigint,
    versao bigint NOT NULL DEFAULT 1
);
CREATE TABLE usuario (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    perfil_id bigint NOT NULL REFERENCES perfil,
    nome varchar(150) NOT NULL CHECK (btrim(nome) <> ''),
    login varchar(60) NOT NULL UNIQUE CHECK (login ~ '^[a-z0-9_.-]{3,60}$'),
    senha_hash text NOT NULL CHECK (senha_hash LIKE '$argon2id$%'),
    ativo boolean NOT NULL DEFAULT true,
    tentativas_invalidas integer NOT NULL DEFAULT 0 CHECK (tentativas_invalidas >= 0),
    bloqueado_ate timestamptz,
    ultimo_acesso timestamptz,
    senha_alterada_em timestamptz NOT NULL DEFAULT clock_timestamp(),
    trocar_senha boolean NOT NULL DEFAULT false,
    criado_em timestamptz NOT NULL DEFAULT clock_timestamp(),
    criado_por bigint REFERENCES usuario,
    atualizado_em timestamptz,
    atualizado_por bigint REFERENCES usuario,
    versao bigint NOT NULL DEFAULT 1
);
CREATE INDEX usuario_perfil ON usuario(perfil_id) WHERE ativo;
ALTER TABLE perfil ADD FOREIGN KEY (criado_por) REFERENCES usuario,
                   ADD FOREIGN KEY (atualizado_por) REFERENCES usuario;
CREATE TABLE permissao (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    codigo varchar(100) NOT NULL UNIQUE,
    modulo varchar(50) NOT NULL,
    descricao varchar(200) NOT NULL,
    ativa boolean NOT NULL DEFAULT true,
    criado_em timestamptz NOT NULL DEFAULT clock_timestamp(),
    criado_por bigint REFERENCES usuario,
    atualizado_em timestamptz,
    atualizado_por bigint REFERENCES usuario,
    versao bigint NOT NULL DEFAULT 1
);
CREATE TABLE perfil_permissao (
    perfil_id bigint NOT NULL REFERENCES perfil,
    permissao_id bigint NOT NULL REFERENCES permissao,
    registrado_em timestamptz NOT NULL DEFAULT clock_timestamp(),
    registrado_por bigint REFERENCES usuario,
    operacao_id uuid NOT NULL DEFAULT gen_random_uuid(),
    PRIMARY KEY (perfil_id,permissao_id)
);
CREATE INDEX acesso_permissao ON perfil_permissao(permissao_id);

CREATE TABLE terminal (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    codigo varchar(30) NOT NULL UNIQUE CHECK (btrim(codigo) <> ''),
    nome varchar(100) NOT NULL,
    localizacao varchar(150),
    ativo boolean NOT NULL DEFAULT true,
    criado_em timestamptz NOT NULL DEFAULT clock_timestamp(),
    criado_por bigint REFERENCES usuario,
    atualizado_em timestamptz,
    atualizado_por bigint REFERENCES usuario,
    versao bigint NOT NULL DEFAULT 1
);
CREATE TABLE sessao_usuario (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    usuario_id bigint NOT NULL REFERENCES usuario,
    terminal_id bigint NOT NULL REFERENCES terminal,
    inicio_em timestamptz NOT NULL DEFAULT now(),
    ultimo_uso_em timestamptz NOT NULL DEFAULT now(),
    expira_em timestamptz NOT NULL DEFAULT now() + interval '15 minutes',
    encerrada_em timestamptz,
    motivo_encerramento varchar(100),
    CHECK (expira_em > inicio_em),
    CHECK (encerrada_em IS NULL OR encerrada_em >= inicio_em)
);
CREATE INDEX sessao_aberta ON sessao_usuario(usuario_id,expira_em) WHERE encerrada_em IS NULL;
CREATE INDEX sessao_terminal ON sessao_usuario(terminal_id);

CREATE TABLE auditoria (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    usuario_id bigint REFERENCES usuario,
    sessao_id uuid REFERENCES sessao_usuario,
    terminal_id bigint REFERENCES terminal,
    data_hora timestamptz NOT NULL DEFAULT clock_timestamp(),
    modulo varchar(50) NOT NULL,
    acao varchar(100) NOT NULL,
    entidade varchar(100), entidade_id varchar(100),
    dados_anteriores jsonb, dados_posteriores jsonb,
    motivo text,
    resultado varchar(20) NOT NULL CHECK (resultado IN ('SUCESSO','FALHA','NEGADO')),
    operacao_id uuid NOT NULL DEFAULT gen_random_uuid()
);
CREATE INDEX auditoria_data ON auditoria(data_hora DESC);
CREATE INDEX auditoria_usuario ON auditoria(usuario_id,data_hora DESC);
CREATE INDEX auditoria_alvo ON auditoria(entidade,entidade_id);
CREATE INDEX auditoria_operacao ON auditoria(operacao_id);
CREATE INDEX auditoria_modulo ON auditoria(modulo,acao);

CREATE TABLE categoria (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nome varchar(100) NOT NULL CHECK (btrim(nome) <> ''),
    descricao varchar(250),
    ativa boolean NOT NULL DEFAULT true,
    criado_em timestamptz NOT NULL DEFAULT clock_timestamp(),
    criado_por bigint REFERENCES usuario,
    atualizado_em timestamptz,
    atualizado_por bigint REFERENCES usuario,
    versao bigint NOT NULL DEFAULT 1
);
CREATE UNIQUE INDEX categoria_nome ON categoria(lower(btrim(nome)));
CREATE TABLE produto (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    categoria_id bigint NOT NULL REFERENCES categoria,
    codigo varchar(30) NOT NULL UNIQUE CHECK (codigo = upper(btrim(codigo)) AND codigo <> ''),
    codigo_barras varchar(50) UNIQUE CHECK (btrim(codigo_barras) <> ''),
    nome varchar(150) NOT NULL CHECK (btrim(nome) <> ''),
    descricao text,
    unidade varchar(5) NOT NULL CHECK (unidade IN ('UN','KG','L')),
    origem varchar(20) NOT NULL CHECK (origem IN ('PRODUCAO','REVENDA')),
    controla_estoque boolean NOT NULL DEFAULT true,
    estoque_minimo numeric(14,3) NOT NULL DEFAULT 0 CHECK (estoque_minimo >= 0 AND estoque_minimo <> 'NaN'),
    disponivel_venda boolean NOT NULL DEFAULT true,
    ativo boolean NOT NULL DEFAULT true,
    criado_em timestamptz NOT NULL DEFAULT clock_timestamp(),
    criado_por bigint REFERENCES usuario,
    atualizado_em timestamptz,
    atualizado_por bigint REFERENCES usuario,
    versao bigint NOT NULL DEFAULT 1,
    CHECK (unidade <> 'UN' OR estoque_minimo = trunc(estoque_minimo)),
    CHECK (controla_estoque OR estoque_minimo = 0)
);
CREATE INDEX produto_categoria ON produto(categoria_id);
CREATE INDEX produto_busca ON produto(lower(nome)) WHERE ativo;
CREATE TABLE produto_preco (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    produto_id bigint NOT NULL REFERENCES produto,
    valor numeric(14,4) NOT NULL CHECK (valor > 0 AND valor <> 'NaN'),
    inicio_vigencia timestamptz NOT NULL DEFAULT clock_timestamp(),
    fim_vigencia timestamptz,
    motivo varchar(300) NOT NULL CHECK (btrim(motivo) <> ''),
    criado_em timestamptz NOT NULL DEFAULT clock_timestamp(),
    criado_por bigint REFERENCES usuario,
    atualizado_em timestamptz,
    atualizado_por bigint REFERENCES usuario,
    versao bigint NOT NULL DEFAULT 1,
    CHECK (fim_vigencia IS NULL OR fim_vigencia > inicio_vigencia),
    UNIQUE (id,produto_id)
);
CREATE UNIQUE INDEX preco_aberto ON produto_preco(produto_id) WHERE fim_vigencia IS NULL;
CREATE INDEX preco_historico ON produto_preco(produto_id,inicio_vigencia DESC);

CREATE TABLE cliente (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nome varchar(150) NOT NULL CHECK (btrim(nome) <> ''),
    tipo_pessoa char(2) NOT NULL CHECK (tipo_pessoa IN ('PF','PJ')),
    documento varchar(14) UNIQUE,
    telefone varchar(20), email varchar(150), endereco varchar(250),
    ativo boolean NOT NULL DEFAULT true,
    criado_em timestamptz NOT NULL DEFAULT clock_timestamp(),
    criado_por bigint REFERENCES usuario,
    atualizado_em timestamptz,
    atualizado_por bigint REFERENCES usuario,
    versao bigint NOT NULL DEFAULT 1,
    CHECK ((tipo_pessoa='PF' AND documento ~ '^[0-9]{11}$') OR
           (tipo_pessoa='PJ' AND documento ~ '^[0-9A-Z]{12}[0-9]{2}$'))
);
CREATE INDEX cliente_nome ON cliente(lower(nome));
CREATE INDEX cliente_telefone ON cliente(telefone);
CREATE TABLE fornecedor (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    razao_social varchar(180) NOT NULL CHECK (btrim(razao_social) <> ''),
    nome_fantasia varchar(150),
    tipo_pessoa char(2) NOT NULL CHECK (tipo_pessoa IN ('PF','PJ')),
    documento varchar(14) NOT NULL UNIQUE,
    contato varchar(120), telefone varchar(20), email varchar(150), endereco varchar(250),
    ativo boolean NOT NULL DEFAULT true,
    criado_em timestamptz NOT NULL DEFAULT clock_timestamp(),
    criado_por bigint REFERENCES usuario,
    atualizado_em timestamptz,
    atualizado_por bigint REFERENCES usuario,
    versao bigint NOT NULL DEFAULT 1,
    CHECK ((tipo_pessoa='PF' AND documento ~ '^[0-9]{11}$') OR
           (tipo_pessoa='PJ' AND documento ~ '^[0-9A-Z]{12}[0-9]{2}$'))
);
CREATE INDEX fornecedor_nome ON fornecedor(lower(razao_social));
CREATE INDEX fornecedor_fantasia ON fornecedor(lower(nome_fantasia));
