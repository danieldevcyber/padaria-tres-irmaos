SET LOCAL search_path = padaria, pg_catalog;
INSERT INTO perfil(nome,descricao) VALUES
    ('ADMINISTRADOR','Gestão e conferência da loja'),
    ('OPERADOR','Atendimento e operação do próprio caixa');

INSERT INTO permissao(codigo,modulo,descricao) VALUES
    ('PAINEL','Painel','Indicadores no escopo do perfil'),
    ('CATALOGO','Produtos','Consultar catálogo'),
    ('PRODUTO','Produtos','Gerenciar produtos, preços e categorias'),
    ('ESTOQUE','Estoque','Consultar saldos e disponibilidade'),
    ('MOVIMENTAR','Estoque','Registrar produção, ajustes e perdas'),
    ('FORNECEDOR','Fornecedores','Gerenciar fornecedores e entradas'),
    ('CLIENTE','Clientes','Localizar e cadastrar cliente básico'),
    ('CLIENTE_GERIR','Clientes','Gerenciar dados de clientes'),
    ('CAIXA','Caixa','Operar o próprio caixa'),
    ('CAIXA_GERIR','Caixa','Conferir, suprir e efetuar sangria'),
    ('VENDER','Vendas','Efetuar venda no próprio caixa'),
    ('HISTORICO','Vendas','Consultar as próprias vendas'),
    ('CANCELAR_PEDIR','Vendas','Solicitar cancelamento'),
    ('CANCELAR','Vendas','Autorizar ou rejeitar cancelamento integral'),
    ('RELATORIO','Relatórios','Consultar relatórios gerenciais'),
    ('AUDITORIA','Auditoria','Consultar registros de auditoria'),
    ('USUARIO','Usuários','Gerenciar acessos'),
    ('SENHA','Usuários','Alterar a própria senha');
INSERT INTO perfil_permissao(perfil_id,permissao_id)
    SELECT f.id,p.id FROM perfil f CROSS JOIN permissao p
    WHERE f.nome='ADMINISTRADOR' OR p.codigo IN
      ('PAINEL','CATALOGO','ESTOQUE','CLIENTE','CAIXA','VENDER','HISTORICO','CANCELAR_PEDIR','SENHA');

INSERT INTO forma_pagamento(codigo,nome,permite_troco,exige_confirmacao,movimenta_gaveta,ativa)
VALUES ('DINHEIRO','Dinheiro',true,false,true,true),('PIX','Pix',false,true,false,true),
       ('CREDITO','Cartão de crédito',false,true,false,true);
INSERT INTO categoria(nome) VALUES ('Pães'),('Salgados'),('Bolos'),('Bebidas'),('Doces'),('Frios'),('Mercearia');
INSERT INTO terminal(codigo,nome) VALUES ('CAIXA01','Caixa 01');

-- Sem usuário, senha, estoque, venda ou movimento fictício.
REVOKE ALL ON SCHEMA padaria FROM PUBLIC;
GRANT USAGE ON SCHEMA padaria TO padaria_app;
GRANT USAGE ON ALL SEQUENCES IN SCHEMA padaria TO padaria_app;
GRANT SELECT ON perfil,perfil_permissao,permissao,forma_pagamento,terminal TO padaria_app;
GRANT INSERT,SELECT,UPDATE ON usuario,sessao_usuario,categoria,produto,cliente,fornecedor TO padaria_app;
GRANT INSERT,SELECT ON auditoria,movimento_estoque,movimento_caixa,entrada_estoque,entrada_item,
    venda_item,cancelamento_item,pagamento,venda,produto_preco,caixa_sessao,cancelamento TO padaria_app;
GRANT SELECT,INSERT (produto_id,criado_por) ON estoque TO padaria_app;
GRANT UPDATE (fim_vigencia,atualizado_em,atualizado_por,versao) ON produto_preco TO padaria_app;
GRANT UPDATE (status,atualizado_em,atualizado_por,versao) ON venda TO padaria_app;
GRANT UPDATE (status,usuario_fechamento_id,fechamento_em,valor_esperado,valor_contado,
              justificativa,atualizado_em,atualizado_por,versao) ON caixa_sessao TO padaria_app;
GRANT UPDATE (status,autorizado_por,decidido_em,concluido_em,motivo_rejeicao,atualizado_em,
              atualizado_por,versao) ON cancelamento TO padaria_app;
