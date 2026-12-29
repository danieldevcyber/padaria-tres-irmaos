# PostgreSQL e operação do MVP

## Banco local para Windows x64

O comando normal continua sendo `mvn clean javafx:run`. O perfil Maven `postgres-local-windows` inclui binários de PostgreSQL 18.7 da distribuição Zonky. O arquivo é descompactado na primeira utilização em uma pasta privada da aplicação. Se presentes, as bibliotecas do runtime Visual C++ do JDK são copiadas para o diretório dos binários locais. Não é necessário alterar as DLLs do Windows ou abrir porta externa.

O diretório de operação é `%LOCALAPPDATA%\Padaria3Irmaos\postgres`. A base é específica do perfil do Windows. Para compartilhar os dados entre operadores da mesma máquina, abra a aplicação a partir do mesmo perfil do Windows e use contas individuais **da aplicação**. Para várias máquinas, use uma infraestrutura central após homologação.

- `data` contém o cluster PostgreSQL.
- `pg-18.7` contém os binários. O servidor é iniciado e encerrado pelo programa.
- `owner.key` e `app.key` são chaves técnicas geradas localmente. Não são as senhas dos funcionários. Nunca envie esses arquivos nem publique o diretório.
- `instance.lock` evita duas instâncias simultâneas na mesma pasta. É o bloqueio do processo que importa, não a existência do arquivo.
- `startup.log` e `postgres.log` permitem diagnosticar problemas de inicialização.

O modelo local pressupõe confiança no perfil Windows que possui o cluster. Quem controla os arquivos da conta do Windows pode administrar o banco. Os perfis do aplicativo não protegem contra o administrador do computador. Não distribua as chaves de um banco central aos terminais de um ambiente não confiável.

### Backup e atualização

Antes de atualizar, feche o aplicativo sem interromper uma gravação. Aguarde a saída do Maven e confirme que o servidor privado foi encerrado. Faça uma cópia consistente da pasta inteira com o servidor parado. Armazene a cópia protegida e separada da estação. Teste a restauração em ambiente isolado, na mesma versão principal do PostgreSQL, antes de confiar na cópia. Não faça a restauração por cima da única cópia disponível. Programe backups e recuperação antes de iniciar a operação real.

As migrações ficam em `src/main/resources/db/migration`. Cada uma deve ser imutável após a implantação. Para mudar o modelo, acrescente uma nova migração versionada. O aplicativo não apaga o banco em caso de divergência. A tabela técnica do Flyway fica separada das 24 tabelas de negócio.

## Modo de conexão externa

Para usar o serviço da máquina, configure a chave de `padaria_app` em `%LOCALAPPDATA%\Padaria3Irmaos\localhost.key` para o banco já migrado em `localhost:5432/padaria`. A configuração por `PADARIA_DB_URL` tem prioridade sobre esse arquivo. O aplicativo não toca em serviços já existentes quando está no modo local. Se `PADARIA_DB_URL` for definida, ele usa exclusivamente a conexão informada e não faz instalação local nem migração automática externa. Um erro não provoca troca silenciosa de base.

| Variável | Finalidade |
|---|---|
| PADARIA_DB_URL | Endereço JDBC de um banco exclusivo da padaria. Em rede, exigir TLS com verificação de identidade do servidor, por exemplo `jdbc:postgresql://servidor:5432/padaria?sslmode=verify-full`. |
| PADARIA_DB_USER | Usuário técnico limitado com os privilégios de padaria_app. |
| PADARIA_DB_PASSWORD | Senha do login técnico. Fornecer por configuração protegida, sem incluir no repositório. |
| PADARIA_TERMINAL | Código de terminal ativo. O valor padrão é CAIXA01. |

O administrador do banco deve criar uma base UTF-8 dedicada, um papel padaria_app sem privilégios administrativos e uma conta de migração distinta. O papel de execução não deve ter CREATE no schema padaria. O provisionamento requer suporte a btree_gist. Execute as migrações com Flyway, schema padrão padaria, histórico flyway_schema_history e localização filesystem:src/main/resources/db/migration. As migrações gerenciam a extensão e os privilégios das tabelas e visões. Para outros terminais, cadastre códigos distintos em terminal com a conta de administração da base antes de iniciar as estações. Restrinja o acesso ao primeiro login até a criação do administrador legítimo.

O acesso JDBC direto é indicado apenas para ambiente de confiança. Para estações não confiáveis, antes da distribuição faça a separação da camada de serviços em um servidor e não disponibilize o login técnico de escrita ao usuário final.

## Regras aplicadas

- A conta admin é criada uma única vez, sob bloqueio transacional. Senhas são individuais, com Argon2id e salt aleatório. Tentativas inválidas consecutivas têm bloqueio progressivo a partir da quinta tentativa. O acesso expira após 15 minutos sem operação autorizada.
- O administrador administra o catálogo, recebe mercadorias, decide estornos, ajusta estoque e caixa, consulta relatórios e gerencia usuários. O operador tem acesso ao atendimento, pesquisa de clientes restrita, estoque, produtos ativos, próprio caixa e próprias vendas. Sem permissão, a camada de serviços recusa a ação mesmo que o botão seja invocado.
- O estoque não admite saldo negativo. Movimentações positivas e negativas são registradas, e o saldo é atualizado pelo gatilho na mesma transação. O produto pode ser cadastrado sem controle de saldo. O controle fica definido no cadastro e a unidade não muda após uma operação.
- O PDV valida preços e saldos novamente na conclusão. Uma venda usa uma única forma de pagamento. Valores de itens usam arredondamento comercial para centavos e quantidades de KG/L aceitam três casas. Em UN são aceitos somente inteiros.
- Uma venda gera itens, pagamento, movimento de caixa, baixas de estoque e auditoria. Uma falha desfaz o conjunto. Chaves de idempotência impedem a repetição da mesma confirmação. Consulte o histórico após perda de conexão antes de iniciar nova venda.
- O operador solicita cancelamento integral de suas vendas. Um administrador revisa a devolução e a destinação por item. O turno original permanece preservado, com compensação no turno aberto. Só o retorno explicitamente marcado para reposição recompõe o estoque.
- Custo de entrada não altera preço comercial. Lote e validade são informações de recebimento, sem rastreio quantitativo por lote.
- A prévia de cada relatório mostra até 1.000 linhas. O histórico mostra até 500 vendas por consulta. Use os filtros de período para reduzir o conjunto. Vendas concluídas usam o estado atual do registro. A conciliação de pagamentos considera a data de cada recebimento e estorno. Categorias de relatórios correspondem à classificação atual do produto.

## Limites de homologação

O MVP não substitui a verificação dos requisitos fiscais e operacionais da loja. Integrações de Pix, cartão, impressora, balança, backup automático, fichas técnicas de produção, emissão fiscal, descontos e devoluções parciais não estão habilitadas. A aplicação utiliza o JasperReports para visualizar e exportar os [17 relatórios](relatorios.md) com as visões PostgreSQL. O perfil administrador pode gerar PDFs. Restrinja o acesso aos arquivos exportados. Não use dados reais antes de revisar permissões, recuperação e processos de conferência.
