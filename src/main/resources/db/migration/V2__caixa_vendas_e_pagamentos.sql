SET LOCAL search_path = padaria, pg_catalog;

CREATE DOMAIN valor_monetario AS numeric(14,2) CHECK (VALUE >= 0 AND VALUE <> 'NaN');
CREATE DOMAIN quantidade_positiva AS numeric(14,3) CHECK (VALUE > 0 AND VALUE <> 'NaN');

CREATE TABLE caixa_sessao (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    terminal_id bigint NOT NULL REFERENCES terminal,
    usuario_abertura_id bigint NOT NULL REFERENCES usuario,
    usuario_fechamento_id bigint REFERENCES usuario,
    abertura_em timestamptz NOT NULL DEFAULT clock_timestamp(),
    fechamento_em timestamptz,
    valor_inicial valor_monetario NOT NULL,
    valor_esperado valor_monetario,
    valor_contado valor_monetario,
    diferenca numeric(14,2) GENERATED ALWAYS AS (valor_contado - valor_esperado) STORED,
    status varchar(20) NOT NULL DEFAULT 'ABERTO',
    justificativa text,
    criado_em timestamptz NOT NULL DEFAULT clock_timestamp(),
    criado_por bigint REFERENCES usuario,
    atualizado_em timestamptz,
    atualizado_por bigint REFERENCES usuario,
    versao bigint NOT NULL DEFAULT 1,
    CHECK (fechamento_em >= abertura_em),
    CHECK ((status='ABERTO' AND fechamento_em IS NULL AND usuario_fechamento_id IS NULL
            AND valor_contado IS NULL AND valor_esperado IS NULL)
        OR (status='FECHADO' AND fechamento_em IS NOT NULL AND usuario_fechamento_id IS NOT NULL
            AND valor_contado IS NOT NULL AND valor_esperado IS NOT NULL)),
    CHECK (diferenca = 0 OR nullif(btrim(justificativa),'') IS NOT NULL)
);
CREATE UNIQUE INDEX caixa_terminal_aberto ON caixa_sessao(terminal_id) WHERE status='ABERTO';
CREATE UNIQUE INDEX caixa_operador_aberto ON caixa_sessao(usuario_abertura_id) WHERE status='ABERTO';
CREATE INDEX caixa_abertura ON caixa_sessao(abertura_em DESC);
CREATE INDEX caixa_operador ON caixa_sessao(usuario_abertura_id,abertura_em DESC);

CREATE TABLE forma_pagamento (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    codigo varchar(30) NOT NULL UNIQUE,
    nome varchar(60) NOT NULL,
    permite_troco boolean NOT NULL,
    exige_confirmacao boolean NOT NULL,
    movimenta_gaveta boolean NOT NULL,
    ativa boolean NOT NULL DEFAULT true,
    criado_em timestamptz NOT NULL DEFAULT clock_timestamp(),
    criado_por bigint REFERENCES usuario,
    atualizado_em timestamptz,
    atualizado_por bigint REFERENCES usuario,
    versao bigint NOT NULL DEFAULT 1,
    CHECK (NOT permite_troco OR movimenta_gaveta)
);

CREATE TABLE venda (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    numero bigint GENERATED ALWAYS AS IDENTITY UNIQUE,
    caixa_sessao_id bigint NOT NULL REFERENCES caixa_sessao,
    usuario_id bigint NOT NULL REFERENCES usuario,
    cliente_id bigint REFERENCES cliente,
    data_venda timestamptz NOT NULL DEFAULT clock_timestamp(),
    status varchar(30) NOT NULL CHECK (status IN ('EM_EDICAO','PENDENTE_PAGAMENTO','CONCLUIDA','CANCELADA','ABANDONADA')),
    subtotal valor_monetario NOT NULL,
    desconto valor_monetario NOT NULL DEFAULT 0,
    total valor_monetario NOT NULL,
    operacao_id uuid NOT NULL UNIQUE,
    observacao text,
    criado_em timestamptz NOT NULL DEFAULT clock_timestamp(),
    criado_por bigint REFERENCES usuario,
    atualizado_em timestamptz,
    atualizado_por bigint REFERENCES usuario,
    versao bigint NOT NULL DEFAULT 1,
    CHECK (total = subtotal - desconto),
    CHECK (total > 0 OR status NOT IN ('CONCLUIDA','CANCELADA'))
);
CREATE INDEX venda_data ON venda(data_venda DESC,status);
CREATE INDEX venda_usuario ON venda(usuario_id,data_venda DESC);
CREATE INDEX venda_cliente ON venda(cliente_id,data_venda DESC) WHERE cliente_id IS NOT NULL;
CREATE INDEX venda_caixa ON venda(caixa_sessao_id);

CREATE TABLE venda_item (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    venda_id bigint NOT NULL REFERENCES venda,
    produto_id bigint NOT NULL REFERENCES produto,
    produto_preco_id bigint NOT NULL,
    sequencia integer NOT NULL CHECK (sequencia > 0),
    nome_produto varchar(150) NOT NULL,
    unidade varchar(5) NOT NULL CHECK (unidade IN ('UN','KG','L')),
    controla_estoque boolean NOT NULL,
    quantidade quantidade_positiva NOT NULL,
    preco_unitario numeric(14,4) NOT NULL CHECK (preco_unitario > 0 AND preco_unitario <> 'NaN'),
    desconto valor_monetario NOT NULL DEFAULT 0,
    valor_total valor_monetario NOT NULL,
    registrado_em timestamptz NOT NULL DEFAULT clock_timestamp(),
    registrado_por bigint NOT NULL REFERENCES usuario,
    operacao_id uuid NOT NULL,
    FOREIGN KEY (produto_preco_id,produto_id) REFERENCES produto_preco(id,produto_id),
    UNIQUE (venda_id,sequencia),
    UNIQUE (id,produto_id),
    CHECK (unidade <> 'UN' OR quantidade=trunc(quantidade)),
    CHECK (valor_total = round(quantidade * preco_unitario,2) - desconto)
);
CREATE INDEX venda_item_produto ON venda_item(produto_id);
CREATE INDEX venda_item_preco ON venda_item(produto_preco_id);

CREATE TABLE pagamento (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    venda_id bigint NOT NULL REFERENCES venda,
    forma_pagamento_id bigint NOT NULL REFERENCES forma_pagamento,
    tipo varchar(20) NOT NULL CHECK (tipo IN ('RECEBIMENTO','ESTORNO')),
    pagamento_origem_id bigint,
    valor valor_monetario NOT NULL CHECK (valor > 0),
    valor_recebido valor_monetario,
    troco valor_monetario NOT NULL DEFAULT 0,
    status varchar(25) NOT NULL CHECK (status IN ('PENDENTE','CONFIRMADO','RECUSADO','CANCELADO')),
    referencia_externa varchar(150),
    provedor varchar(80),
    confirmado_em timestamptz,
    operacao_id uuid NOT NULL UNIQUE,
    criado_em timestamptz NOT NULL DEFAULT clock_timestamp(),
    criado_por bigint REFERENCES usuario,
    atualizado_em timestamptz,
    atualizado_por bigint REFERENCES usuario,
    versao bigint NOT NULL DEFAULT 1,
    UNIQUE (id,venda_id,forma_pagamento_id),
    UNIQUE (id,forma_pagamento_id),
    FOREIGN KEY (pagamento_origem_id,venda_id,forma_pagamento_id) REFERENCES pagamento(id,venda_id,forma_pagamento_id),
    CHECK ((tipo='RECEBIMENTO') = (pagamento_origem_id IS NULL)),
    CHECK ((status='CONFIRMADO') = (confirmado_em IS NOT NULL)),
    CHECK ((referencia_externa IS NULL) = (provedor IS NULL)),
    CHECK (coalesce(valor_recebido,valor) - troco = valor)
);
CREATE INDEX pagamento_venda ON pagamento(venda_id,tipo,status);
CREATE INDEX pagamento_modalidade ON pagamento(forma_pagamento_id,confirmado_em);
CREATE UNIQUE INDEX pagamento_referencia ON pagamento(provedor,referencia_externa) WHERE referencia_externa IS NOT NULL;
CREATE UNIQUE INDEX um_estorno_integral ON pagamento(pagamento_origem_id) WHERE status IN ('CONFIRMADO','PENDENTE');

CREATE TABLE movimento_caixa (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    caixa_sessao_id bigint NOT NULL REFERENCES caixa_sessao,
    pagamento_id bigint UNIQUE,
    tipo varchar(30) NOT NULL CHECK (tipo IN ('VENDA','SANGRIA','SUPRIMENTO','ESTORNO')),
    forma_pagamento_id bigint NOT NULL REFERENCES forma_pagamento,
    valor valor_monetario NOT NULL CHECK (valor > 0),
    movimento_origem_id bigint UNIQUE REFERENCES movimento_caixa,
    motivo text,
    registrado_em timestamptz NOT NULL DEFAULT clock_timestamp(),
    registrado_por bigint NOT NULL REFERENCES usuario,
    operacao_id uuid NOT NULL,
    FOREIGN KEY (pagamento_id,forma_pagamento_id) REFERENCES pagamento(id,forma_pagamento_id),
    CHECK ((tipo IN ('VENDA','ESTORNO')) = (pagamento_id IS NOT NULL)),
    CHECK ((tipo='ESTORNO') = (movimento_origem_id IS NOT NULL)),
    CHECK (tipo='VENDA' OR nullif(btrim(motivo),'') IS NOT NULL)
);
CREATE INDEX movimento_caixa_sessao ON movimento_caixa(caixa_sessao_id,registrado_em);
CREATE INDEX movimento_caixa_tipo ON movimento_caixa(tipo,registrado_em);
CREATE INDEX movimento_caixa_operacao ON movimento_caixa(operacao_id);

CREATE TABLE cancelamento (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    venda_id bigint NOT NULL REFERENCES venda,
    solicitado_por bigint NOT NULL REFERENCES usuario,
    autorizado_por bigint REFERENCES usuario,
    solicitado_em timestamptz NOT NULL DEFAULT clock_timestamp(),
    decidido_em timestamptz,
    concluido_em timestamptz,
    motivo text NOT NULL CHECK (btrim(motivo) <> ''),
    motivo_rejeicao text,
    status varchar(30) NOT NULL CHECK (status IN ('SOLICITADO','AUTORIZADO','REJEITADO','AGUARDANDO_ESTORNO','CONCLUIDO')),
    valor valor_monetario NOT NULL CHECK (valor > 0),
    operacao_id uuid NOT NULL UNIQUE,
    criado_em timestamptz NOT NULL DEFAULT clock_timestamp(),
    criado_por bigint REFERENCES usuario,
    atualizado_em timestamptz,
    atualizado_por bigint REFERENCES usuario,
    versao bigint NOT NULL DEFAULT 1,
    CHECK ((status='SOLICITADO') = (decidido_em IS NULL)),
    CHECK ((status='SOLICITADO') = (autorizado_por IS NULL)),
    CHECK ((status='CONCLUIDO') = (concluido_em IS NOT NULL)),
    CHECK (status <> 'REJEITADO' OR nullif(btrim(motivo_rejeicao),'') IS NOT NULL)
);
CREATE UNIQUE INDEX cancelamento_unico ON cancelamento(venda_id) WHERE status <> 'REJEITADO';
CREATE INDEX cancelamento_solicitante ON cancelamento(solicitado_por,solicitado_em DESC);
CREATE INDEX cancelamento_status ON cancelamento(status,solicitado_em DESC);
CREATE TABLE cancelamento_item (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    cancelamento_id bigint NOT NULL REFERENCES cancelamento,
    venda_item_id bigint NOT NULL REFERENCES venda_item,
    quantidade quantidade_positiva NOT NULL,
    quantidade_reposta numeric(14,3) NOT NULL,
    destinacao varchar(30) NOT NULL CHECK (destinacao IN ('REPOSICAO','DESCARTE','SEM_RETORNO')),
    motivo text,
    registrado_em timestamptz NOT NULL DEFAULT clock_timestamp(),
    registrado_por bigint NOT NULL REFERENCES usuario,
    operacao_id uuid NOT NULL,
    UNIQUE (cancelamento_id,venda_item_id),
    CHECK (quantidade_reposta BETWEEN 0 AND quantidade),
    CHECK ((destinacao='REPOSICAO') = (quantidade_reposta > 0))
);
CREATE INDEX cancelamento_venda_item ON cancelamento_item(venda_item_id);
