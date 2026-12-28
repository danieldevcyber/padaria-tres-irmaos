SET LOCAL search_path = padaria,pg_catalog;

-- Uma linha por venda. Pagamentos e itens são agregados separadamente.
CREATE VIEW vw_vendas_resumo AS
SELECT v.id,v.numero,v.data_venda,v.usuario_id,u.nome AS operador,v.cliente_id,c.nome AS cliente,
       v.caixa_sessao_id,v.subtotal,v.desconto,v.total,v.status,p.formas,
       x.id AS cancelamento_id,x.status AS cancelamento_status,x.motivo,x.concluido_em
  FROM venda v JOIN usuario u ON u.id=v.usuario_id LEFT JOIN cliente c ON c.id=v.cliente_id
  LEFT JOIN cancelamento x ON x.venda_id=v.id AND x.status <> 'REJEITADO'
  LEFT JOIN LATERAL (SELECT string_agg(f.nome,', ' ORDER BY f.id) formas FROM pagamento pg
       JOIN forma_pagamento f ON f.id=pg.forma_pagamento_id
       WHERE pg.venda_id=v.id AND pg.tipo='RECEBIMENTO' AND pg.status='CONFIRMADO') p ON true;

CREATE VIEW vw_vendas_itens AS
SELECT v.numero,v.data_venda,v.status,v.usuario_id,i.id,i.venda_id,i.produto_id,i.sequencia,
       i.nome_produto,i.unidade,i.quantidade,i.preco_unitario,i.desconto,i.valor_total
FROM venda v JOIN venda_item i ON i.venda_id=v.id;

CREATE VIEW vw_pagamentos_resumo AS
SELECT p.id,p.venda_id,v.numero,p.confirmado_em,f.codigo,f.nome AS modalidade,p.tipo,
       CASE WHEN p.tipo='ESTORNO' THEN -p.valor ELSE p.valor END AS valor_liquido,
       p.valor_recebido,p.troco,m.caixa_sessao_id,m.registrado_por
FROM pagamento p JOIN forma_pagamento f ON f.id=p.forma_pagamento_id JOIN venda v ON v.id=p.venda_id
JOIN movimento_caixa m ON m.pagamento_id=p.id WHERE p.status='CONFIRMADO';

CREATE VIEW vw_estoque_atual AS
SELECT p.id,p.codigo,p.codigo_barras,p.nome,p.categoria_id,c.nome AS categoria,p.unidade,p.origem,p.ativo,
       p.disponivel_venda,p.controla_estoque,p.estoque_minimo,p.versao,e.quantidade_atual,
       p.controla_estoque AND e.quantidade_atual <= p.estoque_minimo AS reposicao,
       pr.id AS preco_id,pr.valor AS preco,
       p.ativo AND c.ativa AND p.disponivel_venda AND pr.id IS NOT NULL
            AND (NOT p.controla_estoque OR coalesce(e.quantidade_atual,0)>0) AS vendavel
FROM produto p JOIN categoria c ON c.id=p.categoria_id LEFT JOIN estoque e ON e.produto_id=p.id
LEFT JOIN produto_preco pr ON pr.produto_id=p.id AND pr.inicio_vigencia<=statement_timestamp()
    AND (pr.fim_vigencia IS NULL OR pr.fim_vigencia>statement_timestamp());

CREATE VIEW vw_movimentacoes_estoque AS
SELECT m.id,m.registrado_em,m.produto_id,p.codigo,p.nome,p.unidade,m.tipo,m.quantidade,
       m.saldo_anterior,m.saldo_posterior,m.motivo,u.nome AS responsavel,m.operacao_id
FROM movimento_estoque m JOIN produto p ON p.id=m.produto_id JOIN usuario u ON u.id=m.registrado_por;

CREATE VIEW vw_fechamento_caixa AS
SELECT c.id,c.terminal_id,t.nome AS terminal,c.usuario_abertura_id,u.nome AS operador,
       c.abertura_em,c.fechamento_em,c.status,c.valor_inicial,c.valor_contado,c.diferenca,c.justificativa,
       coalesce(x.dinheiro,0) AS dinheiro,coalesce(x.pix,0) AS pix,coalesce(x.credito,0) AS credito,
       coalesce(x.suprimento,0) AS suprimento,coalesce(x.sangria,0) AS sangria,
       coalesce(c.valor_esperado,c.valor_inicial+coalesce(x.gaveta,0)) AS esperado
FROM caixa_sessao c JOIN terminal t ON t.id=c.terminal_id JOIN usuario u ON u.id=c.usuario_abertura_id
LEFT JOIN LATERAL (
    SELECT sum(sinal) FILTER (WHERE f.movimenta_gaveta) gaveta,
           sum(sinal) FILTER (WHERE f.codigo='DINHEIRO' AND m.tipo IN ('VENDA','ESTORNO')) dinheiro,
           sum(sinal) FILTER (WHERE f.codigo='PIX') pix,
           sum(sinal) FILTER (WHERE f.codigo='CREDITO') credito,
           sum(valor) FILTER (WHERE m.tipo='SUPRIMENTO') suprimento,
           sum(valor) FILTER (WHERE m.tipo='SANGRIA') sangria
    FROM (SELECT *,CASE WHEN tipo IN ('ESTORNO','SANGRIA') THEN -valor ELSE valor END sinal
          FROM movimento_caixa WHERE caixa_sessao_id=c.id) m JOIN forma_pagamento f ON f.id=m.forma_pagamento_id
) x ON true;

CREATE VIEW vw_cancelamentos AS
SELECT c.id,v.numero,c.valor,c.status,c.solicitado_em,c.concluido_em,c.motivo,c.motivo_rejeicao,
       u.nome AS solicitante,a.nome AS autorizador
FROM cancelamento c JOIN venda v ON v.id=c.venda_id JOIN usuario u ON u.id=c.solicitado_por
LEFT JOIN usuario a ON a.id=c.autorizado_por;

CREATE VIEW vw_historico_precos AS
SELECT p.codigo,p.nome,pr.produto_id,pr.valor,pr.inicio_vigencia,pr.fim_vigencia,pr.motivo,u.nome AS responsavel
FROM produto_preco pr JOIN produto p ON p.id=pr.produto_id LEFT JOIN usuario u ON u.id=pr.criado_por;

CREATE VIEW vw_entradas_fornecedor AS
SELECT e.id,f.razao_social,e.numero_documento,e.serie_documento,e.data_recebimento,
       e.valor_total,e.status,u.nome AS responsavel
FROM entrada_estoque e JOIN fornecedor f ON f.id=e.fornecedor_id LEFT JOIN usuario u ON u.id=e.criado_por;

GRANT SELECT ON vw_vendas_resumo,vw_vendas_itens,vw_pagamentos_resumo,vw_estoque_atual,
    vw_movimentacoes_estoque,vw_fechamento_caixa,vw_cancelamentos,vw_historico_precos,vw_entradas_fornecedor TO padaria_app;
