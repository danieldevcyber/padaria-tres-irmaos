# Padaria 3 Irmãos — protótipo de interface

Protótipo desktop da Fase 1, com navegação JavaFX/FXML, tema CSS e dados fictícios. Não conecta ao PostgreSQL e não grava vendas, estoque, caixa ou usuários.

## Requisitos para executar

- JDK 25 (JavaFX 25 requer JDK 23 ou posterior).
- Maven 3.9 ou superior; o Maven Wrapper ainda não foi incluído.
- Desktop Windows, Linux ou macOS com suporte às dependências nativas JavaFX.

JavaFX está fixado em `25.0.2` no `pom.xml`; esta versão é publicada no Maven Central. Para execução, use `mvn clean javafx:run`. O ambiente em que este protótipo foi preparado tinha JDK 21 e não tinha Maven, então o build não foi executado aqui.

## Acesso demonstrativo

- Administrador: `admin` / `admin123`
- Operador: `operador` / `admin123`

As contas e permissões são apenas demonstração, não formam autenticação segura. O operador vê menu reduzido; a autorização efetiva deverá ser aplicada nos serviços quando a camada real for construída.

## Telas incluídas

1. Login.
2. Dashboard com conteúdo por perfil.
3. Frente de caixa com busca, carrinho, soma e confirmação simulada.
4. Produtos com busca e acesso à seção de categorias.
5. Estoque com saldo, mínimos e acesso a movimentações.
6. Fornecedores e entradas demonstrativas.
7. Histórico de vendas.
8. Abertura e fechamento de caixa demonstrativos.
9. Relatórios com filtro e estado de prévia.
10. Usuários, somente na navegação de administrador.

Categorias estão agrupadas em Produtos e movimentações em Estoque, seguindo o agrupamento do PDF. Configurações ficam fora do MVP, conforme decisão do usuário. Exportação JasperReports, formulários completos de manutenção, autorização segura, persistência, auditoria, regras fiscais e operação multiestação não fazem parte deste protótipo.

## Organização

```text
src/main/java/br/com/padaria3irmaos/
  App.java                     inicialização e troca de cenas
  controller/                  controllers JavaFX, eventos e navegação
  model/                       modelos de tela, perfil e sessão de demonstração
  service/                     autenticação e dados simulados
src/main/resources/
  fxml/                        views FXML por tela
  css/theme.css                tokens e estilos compartilhados
  images/padaria-logo.png      logo fornecido, convertido de WebP para PNG
docs/                          decisões e passagem de fase
```

Os controllers não consultam banco de dados. `DemoData` abastece as tabelas; os serviços reais, repositórios, autenticação e persistência pertencem às próximas fases. Não há módulo JDBC, driver PostgreSQL, Jaspersoft Studio ou dependência JasperReports nesta fase.

## Componentes e decisões de interface

- Menu lateral e cabeçalho de perfil comuns no workspace.
- Tabelas JavaFX para catálogo, estoque, vendas, fornecedores e usuários.
- Campos de busca e filtros, cartões de resumo, badges de situação e mensagens de feedback.
- Paleta derivada do logo com marrom escuro `#66281D`, terracota `#C96332`, dourado `#F7B941` e creme `#F4E5C1`, sobre fundo neutro.
- Layouts em containers JavaFX redimensionáveis, sem posicionamento absoluto; janela mínima de 1080 × 700.
- As ações e os totais são simulados. Venda por peso aparece identificada por unidade, mas não há precisão de balança nem política de arredondamento implementada.

## Próximos passos de UX

- Instalar JDK 25 e Maven, abrir o projeto no IDE e validar o protótipo em máquina com interface gráfica.
- Refinar tamanhos para as resoluções de hardware aprovadas e contrastes em telas reais.
- Completar formulários, filtros funcionais, atalhos de teclado e estados de carregamento/erro.
- Validar com operador e administrador e registrar evidências de usabilidade.
- Só depois integrar regras de negócio e banco, conforme autorização das fases.

## Licenças e dependências

OpenJFX está sob GPLv2 com Classpath Exception. Avalie a distribuição e as licenças do JDK/distribuidor antes de publicar ou usar comercialmente. A versão exata do Jaspersoft Studio/JasperReports será escolhida quando a integração de relatórios entrar no escopo.
