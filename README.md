# Padaria 3 Irmãos

Aplicação desktop de gestão interna. Java 25, JavaFX 25.0.2, FXML, PostgreSQL 18 e migrações Flyway. A interface é editável no Scene Builder e usa o tema de `src/main/resources/css/theme.css`.

## Início rápido no Windows x64

1. Tenha um **JDK 25 x64** e Maven instalados. O projeto foi usado com Maven 3.10.3. Confira o Java do **Maven** com `mvn -v`. Se apontar para outra versão, ajuste `JAVA_HOME` para a raiz do JDK, sem o sufixo `bin`, e reinicie o terminal.
2. No terminal da pasta do projeto, execute `mvn clean javafx:run`. A primeira compilação baixa as dependências pelo Maven Central, inclusive o pacote do PostgreSQL.
3. A aplicação **inicia minimizada**. Clique no ícone na barra de tarefas. Aguarde a preparação inicial do banco. Na primeira vez isso pode levar alguns minutos.
4. Em **Primeiro acesso**, o usuário é `admin`. Defina e confirme uma senha de 4 a 128 caracteres. Não há senha padrão. Guarde-a em local seguro.
5. Em **Usuários**, crie uma conta individual com perfil OPERADOR. Ela deverá trocar a senha temporária no primeiro login. Para mudar a própria senha, use **Minha senha** no menu ou o nome da conta na barra compacta.

O banco começa com categorias, formas de pagamento, permissões e o terminal CAIXA01. Não há estoque, contas, compradores ou vendas de demonstração. Não reutilize credenciais do protótipo.

O comando `mvn javafx:run` habilita a barra de título personalizada do JavaFX 25. Para executar a classe `App` diretamente no IntelliJ com a mesma barra, inclua `-Djavafx.enablePreview=true` nas opções da JVM. Sem a opção ou em plataformas incompatíveis, a janela usa a barra padrão do sistema.

## Como registrar a primeira venda

- Em **Produtos → Novo produto**, cadastre código, nome, unidade, categoria e preço. Informe saldo inicial, registre uma produção no estoque ou receba mercadoria em Fornecedores. Se não houver preço ou saldo controlado suficiente, o PDV impedirá a venda.
- Acesse **Caixa → Abrir caixa** com a conta que operará o turno. Informe o dinheiro inicial. Sair da aplicação não fecha o caixa.
- Na **Frente de caixa**, pesquise o produto, defina a quantidade ou o peso e escolha o pagamento. Cliente é opcional. Use vírgula ou ponto decimal sem separador de milhar. Para produtos em kg, 350 g correspondem a 0,350.
- **Dinheiro** calcula o troco. Para **Pix e cartão de crédito**, confira a confirmação real no banco ou na maquininha antes de registrar. O sistema não cobra, não transfere e não emite documento fiscal.
- Consulte a venda em **Vendas**. Para desfazer uma venda concluída, solicite cancelamento. Um administrador revisa o pedido, confirma a devolução financeira feita fora do aplicativo e seleciona a destinação de cada item. Só mercadorias aptas devem voltar ao saldo.
- Encerre o turno em **Caixa → Fechar caixa**. Conte somente dinheiro físico. Diferenças e fechamento por outro responsável exigem justificativa.

O administrador pode ajustar preços, entradas e perdas, gerenciar funcionários e consultar, visualizar e exportar os 17 documentos em **Relatórios**, incluindo a auditoria. O operador tem escopo limitado ao atendimento, produtos ativos, estoque, cadastro básico de cliente, próprio caixa e próprias vendas.

## Relatórios e PDF

Entre como administrador, abra **Relatórios** e escolha um dos 17 modelos. Defina os filtros e use **Gerar prévia**, **Ver documento** ou **Exportar PDF**. O limite de 1.000 linhas vale apenas para a tabela da prévia.

O Maven compila os modelos de `src/main/reports` com JasperReports 7.1.1. No Windows x64, `mvn test "-Dtest=ReportIntegrationTest"` gera os 17 PDFs com dados fictícios em `target/report-examples/`, usando um PostgreSQL descartável. Consulte o [guia de execução por relatório](docs/relatorios.md) para ver filtros, exemplos, fontes de dados e edição no Jaspersoft Studio.

## Onde ficam os dados

Se existir `%LOCALAPPDATA%\Padaria3Irmaos\localhost.key`, o aplicativo usa a chave de padaria_app para acessar localhost:5432/padaria, previamente migrado. PADARIA_DB_URL tem prioridade. Proteja a chave e faça backup desse banco separadamente. O banco privado não é transferido automaticamente. Prefira senhas longas para administradores.

Sem configuração externa, no Windows x64, o aplicativo mantém um PostgreSQL local **por conta do Windows**, em `%LOCALAPPDATA%\Padaria3Irmaos\postgres`. Não usa o diretório de compilação nem um serviço existente. O diretório contém o cluster, binários, chaves técnicas locais e logs. Não distribua essa pasta com o projeto. **Não apague os arquivos .key ou o diretório data.** Restrinja o perfil do Windows e proteja a máquina e as cópias de segurança.

- A execução local é exclusiva. Não abra duas instâncias sobre a mesma pasta.
- O servidor escuta apenas em 127.0.0.1, numa porta local disponível. A conexão usa SCRAM. A aplicação usa um papel diferente do proprietário das migrações.
- Feche a aplicação normalmente e aguarde o fim do processo Maven antes de copiar ou mover a pasta. Use backups consistentes e teste a restauração. Não confie numa cópia feita enquanto o servidor escreve dados.
- Em caso de falha na preparação, consulte `startup.log` e `postgres.log` nessa pasta. Não reinicialize uma base existente para resolver uma falha de conexão.
- O diretório `target` contém somente saídas de compilação e de testes. `mvn clean` não apaga os dados de operação.

**Uso compartilhado** exige um banco central provisionado separadamente, contas técnicas com privilégios mínimos e identificação própria de terminal. Ver [modelo de operação e limites](docs/operacao-postgresql.md). Não compartilhe a pasta do cluster pela rede.

## Verificar a implementação

- `mvn test` executa os testes de negócio e, em Windows x64, cria um cluster PostgreSQL temporário isolado para os testes de integração.
- `mvn test "-Dtest=DesktopTest" "-Dpadaria.uiTest=true"` executa o teste opcional de interface com uma janela JavaFX e um segundo banco descartável. Requer sessão gráfica.
- O diretório de teste é separado do banco local e não usa as credenciais reais.

## Estrutura

- `src/main/resources/db/migration` — tabelas, integridade, cadastros iniciais, privilégios e visões de relatório.
- `src/main/java/br/com/padaria3irmaos/infra` — inicialização local, JDBC e transações.
- `model`, `repository`, `service` — regras, dados, autorização e operações transacionais.
- `controller`, `src/main/resources/fxml`, `css` — interface e fluxos.
- `src/test/java` — verificações automatizadas.

O [registro da fase 1](docs/decisoes-fase-1.md) descreve o antigo protótipo. A entrega atual é um MVP em validação. Pagamentos integrados, emissão fiscal, balança e impressão direta continuam fora desta etapa.
