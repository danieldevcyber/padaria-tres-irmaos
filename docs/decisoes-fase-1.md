# Decisões da Fase 1

## Identidade visual aprovada

Combinar estrutura contemporânea, superfícies neutras e hierarquia clara com as cores quentes do logo. O logo mantém proporção original e aparece no acesso e no lockup da navegação.

## Escopo desta entrega

Protótipo navegável com login, dashboard, PDV, produtos/categorias, estoque/movimentações, fornecedores, histórico, caixa, relatórios e usuários. Configurações ficam fora do MVP. Dados são sintéticos e mantidos apenas em memória.

## Arquitetura

`App` carrega as cenas FXML e a tela de workspace. `WorkspaceController` gerencia navegação e perfil visual. Controllers de tela respondem a eventos e atualizam a view. `DemoData` fornece exemplos e `DemoAuthService` aceita credenciais de demonstração. As próximas fases poderão substituir estes serviços mantendo as views e sem colocar SQL nos controllers.

## Compatibilidade

- JDK 25 e OpenJFX 25.0.2; JavaFX 25 exige JDK 23 ou posterior.
- Maven Compiler Plugin 3.14.1 configura compilação para Java 25.
- JavaFX Maven Plugin 0.0.8 executa `br.com.padaria3irmaos.App`.
- Scene Builder pode editar os arquivos FXML; ele não é dependência de execução.
- Sem PostgreSQL, JDBC, relatórios Jasper ou schema de banco nesta fase.

## Limitações conhecidas

As credenciais são públicas para a demonstração; dados se perdem ao fechar; perfis só controlam a experiência de navegação; várias ações mostram feedback em vez de gravar dados; exportação de PDF e filtros completos não estão ligados; não há validação final em hardware nem teste de usabilidade com pessoas.

## Próxima integração

Definir interfaces de serviços para autenticação, catálogo, estoque, vendas, caixa, relatórios e usuários. Não chamar SQL a partir de controllers. Aprovar regras e matriz de permissões antes de conectar persistência.
