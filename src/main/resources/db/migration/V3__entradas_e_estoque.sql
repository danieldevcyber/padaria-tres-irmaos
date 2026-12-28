SET LOCAL search_path = padaria, pg_catalog;

CREATE TABLE estoque (
    produto_id bigint PRIMARY KEY REFERENCES produto,
    quantidade_atual numeric(14,3) NOT NULL DEFAULT 0 CHECK (quantidade_atual>=0 AND quantidade_atual <> 'NaN'),
    criado_em timestamptz NOT NULL DEFAULT clock_timestamp(),
    criado_por bigint REFERENCES usuario,
    atualizado_em timestamptz,
    atualizado_por bigint REFERENCES usuario,
    versao bigint NOT NULL DEFAULT 1
);
CREATE TABLE entrada_estoque (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    fornecedor_id bigint NOT NULL REFERENCES fornecedor,
    numero_documento varchar(50) CHECK (btrim(numero_documento) <> ''),
    serie_documento varchar(20),
    data_recebimento timestamptz NOT NULL DEFAULT clock_timestamp(),
    valor_total valor_monetario NOT NULL,
    status varchar(20) NOT NULL CHECK (status IN ('RASCUNHO','CONFIRMADA','ESTORNADA')),
    observacao text,
    operacao_id uuid NOT NULL UNIQUE,
    criado_em timestamptz NOT NULL DEFAULT clock_timestamp(),
    criado_por bigint REFERENCES usuario,
    atualizado_em timestamptz,
    atualizado_por bigint REFERENCES usuario,
    versao bigint NOT NULL DEFAULT 1
);
CREATE INDEX entrada_fornecedor ON entrada_estoque(fornecedor_id,data_recebimento DESC);
CREATE INDEX entrada_data ON entrada_estoque(data_recebimento DESC);
CREATE UNIQUE INDEX entrada_documento ON entrada_estoque(fornecedor_id,upper(btrim(numero_documento)),
    coalesce(upper(btrim(serie_documento)),'')) WHERE numero_documento IS NOT NULL;

CREATE TABLE entrada_item (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    entrada_id bigint NOT NULL REFERENCES entrada_estoque,
    produto_id bigint NOT NULL REFERENCES produto,
    sequencia integer NOT NULL CHECK (sequencia > 0),
    quantidade quantidade_positiva NOT NULL,
    custo_unitario numeric(14,4) NOT NULL CHECK (custo_unitario>=0 AND custo_unitario <> 'NaN'),
    valor_total valor_monetario NOT NULL,
    lote varchar(60),
    validade date,
    criado_em timestamptz NOT NULL DEFAULT clock_timestamp(),
    criado_por bigint REFERENCES usuario,
    atualizado_em timestamptz,
    atualizado_por bigint REFERENCES usuario,
    versao bigint NOT NULL DEFAULT 1,
    UNIQUE (entrada_id,sequencia),
    UNIQUE (id,produto_id),
    CHECK (valor_total=round(quantidade*custo_unitario,2))
);
CREATE INDEX entrada_item_produto ON entrada_item(produto_id);
CREATE INDEX entrada_validade ON entrada_item(validade) WHERE validade IS NOT NULL;

CREATE TABLE movimento_estoque (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    produto_id bigint NOT NULL REFERENCES estoque,
    tipo varchar(30) NOT NULL CHECK (tipo IN ('SALDO_INICIAL','COMPRA','PRODUCAO','VENDA','PERDA','VENCIMENTO',
        'CONSUMO_INTERNO','AJUSTE_POSITIVO','AJUSTE_NEGATIVO','ESTORNO_VENDA','ESTORNO_ENTRADA','REVERSAO_ENTRADA','REVERSAO_SAIDA')),
    quantidade quantidade_positiva NOT NULL,
    saldo_anterior numeric(14,3) NOT NULL CHECK (saldo_anterior>=0 AND saldo_anterior <> 'NaN'),
    saldo_posterior numeric(14,3) NOT NULL CHECK (saldo_posterior>=0 AND saldo_posterior <> 'NaN'),
    venda_item_id bigint,
    entrada_item_id bigint,
    movimento_origem_id bigint UNIQUE,
    cancelamento_id bigint REFERENCES cancelamento,
    motivo text,
    registrado_em timestamptz NOT NULL DEFAULT clock_timestamp(),
    registrado_por bigint NOT NULL REFERENCES usuario,
    operacao_id uuid NOT NULL,
    UNIQUE (id,produto_id),
    FOREIGN KEY (venda_item_id,produto_id) REFERENCES venda_item(id,produto_id),
    FOREIGN KEY (entrada_item_id,produto_id) REFERENCES entrada_item(id,produto_id),
    FOREIGN KEY (movimento_origem_id,produto_id) REFERENCES movimento_estoque(id,produto_id),
    CHECK ((tipo IN ('VENDA','ESTORNO_VENDA')) = (venda_item_id IS NOT NULL)),
    CHECK ((tipo IN ('COMPRA','ESTORNO_ENTRADA')) = (entrada_item_id IS NOT NULL)),
    CHECK ((tipo IN ('ESTORNO_VENDA','ESTORNO_ENTRADA','REVERSAO_ENTRADA','REVERSAO_SAIDA')) = (movimento_origem_id IS NOT NULL)),
    CHECK ((tipo='ESTORNO_VENDA') = (cancelamento_id IS NOT NULL)),
    CHECK (tipo IN ('VENDA','COMPRA') OR nullif(btrim(motivo),'') IS NOT NULL),
    CHECK (saldo_posterior = saldo_anterior + CASE
        WHEN tipo IN ('SALDO_INICIAL','COMPRA','PRODUCAO','AJUSTE_POSITIVO','ESTORNO_VENDA','REVERSAO_ENTRADA')
        THEN quantidade ELSE -quantidade END)
);
CREATE UNIQUE INDEX uma_baixa_item ON movimento_estoque(venda_item_id) WHERE tipo='VENDA';
CREATE UNIQUE INDEX uma_entrada_item ON movimento_estoque(entrada_item_id) WHERE tipo='COMPRA';
CREATE UNIQUE INDEX um_saldo_inicial ON movimento_estoque(produto_id) WHERE tipo='SALDO_INICIAL';
CREATE INDEX historico_estoque ON movimento_estoque(produto_id,registrado_em DESC);
CREATE INDEX estoque_tipo ON movimento_estoque(tipo,registrado_em);
CREATE INDEX estoque_operacao ON movimento_estoque(operacao_id);
CREATE INDEX estoque_cancelamento ON movimento_estoque(cancelamento_id);

-- O papel operacional só insere eventos. A escrita do saldo é privativa do gatilho.
CREATE FUNCTION aplicar_movimento() RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER
SET search_path = pg_catalog,padaria,pg_temp AS $$
DECLARE atual numeric; unidade_atual text; entrada boolean;
BEGIN
    SELECT e.quantidade_atual,p.unidade INTO STRICT atual,unidade_atual FROM estoque e
    JOIN produto p ON p.id=e.produto_id WHERE e.produto_id=NEW.produto_id AND p.controla_estoque FOR UPDATE OF e;
    IF unidade_atual='UN' AND NEW.quantidade <> trunc(NEW.quantidade) THEN
        RAISE EXCEPTION 'Quantidade fracionada para unidade' USING ERRCODE='23514';
    END IF;
    entrada := NEW.tipo IN ('SALDO_INICIAL','COMPRA','PRODUCAO','AJUSTE_POSITIVO','ESTORNO_VENDA','REVERSAO_ENTRADA');
    NEW.saldo_anterior := atual;
    NEW.saldo_posterior := atual + CASE WHEN entrada THEN NEW.quantidade ELSE -NEW.quantidade END;
    IF NEW.saldo_posterior < 0 THEN
        RAISE EXCEPTION 'Saldo insuficiente' USING ERRCODE='P3101';
    END IF;
    UPDATE estoque SET quantidade_atual=NEW.saldo_posterior, atualizado_em=clock_timestamp(),
        atualizado_por=NEW.registrado_por, versao=versao+1 WHERE produto_id=NEW.produto_id;
    RETURN NEW;
END $$;
REVOKE ALL ON FUNCTION aplicar_movimento() FROM PUBLIC;
CREATE TRIGGER aplicar_movimento BEFORE INSERT ON movimento_estoque FOR EACH ROW EXECUTE FUNCTION aplicar_movimento();
