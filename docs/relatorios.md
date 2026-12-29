# Relatórios da Padaria 3 Irmãos

## Emitir um relatório

1. Na raiz do projeto, com Maven e JDK 25 x64, execute `mvn clean javafx:run`. Aguarde a compilação e abra a janela pela barra de tarefas. O Studio só é necessário para editar o desenho dos modelos.
2. Entre com um **administrador** e abra **Relatórios**. O backend exige `RELATORIO` ou, para a auditoria, `AUDITORIA`. O perfil operador não possui essas permissões.
3. Escolha um relatório da tabela abaixo. Informe as datas e os filtros desejados. O intervalo inicial vai do primeiro dia do mês até hoje. As duas datas são inclusivas em `America/Sao_Paulo`. Estoque atual e reposição não usam datas.
4. Use **Gerar prévia** para conferir até 1.000 linhas. A busca dentro da tabela só localiza dados nessa prévia. Para alterar o documento, use os filtros superiores. Campos de texto aceitam parte do nome ou valor, ignorando maiúsculas e minúsculas. Selecione **Limpar filtros** para recomeçar.
5. Use **Ver documento** para abrir o documento paginado. Navegue com **Anterior**, **Próxima** e **Ampliar**. Use **Exportar PDF** na tela de relatórios para escolher pasta e nome com extensão `.pdf`. É possível exportar diretamente sem gerar a prévia.

A prévia, o visualizador e a exportação fazem consultas independentes com os filtros selecionados. Dados modificados entre elas podem mudar o resultado. O PDF inclui todos os registros da consulta, mesmo além das 1.000 linhas da prévia. Em consultas muito grandes, reduza o período para limitar o uso de memória. Guarde os documentos em uma pasta com acesso restrito, especialmente os de clientes e auditoria.

## Reproduzir os exemplos sem usar a base da loja

No Windows x64, com JDK 25, execute na raiz do projeto

```powershell
mvn test "-Dtest=ReportIntegrationTest"
```

O teste prepara um PostgreSQL 18 temporário, aplica as migrações, gera dados fictícios e emite um PDF para cada modelo em **`target/report-examples/`**. O nome corresponde ao arquivo da tabela, com extensão `.pdf`. Os dados existem apenas no banco descartável. Para ver os exemplos depois do teste, abra os PDFs antes do próximo `mvn clean`. A execução comum do sistema não carrega esses registros.

Para gerar também imagens da primeira página, acrescente `"-Dpadaria.renderSamples=true"`. Para verificar toda a suíte, incluindo a abertura de uma página no JavaFX, execute `mvn verify "-Dpadaria.uiTest=true"` em uma sessão gráfica do Windows.

## Catálogo, filtros e resultados de exemplo

Os exemplos abaixo servem para conferir os PDFs e repetir consultas com um conjunto equivalente. Para relatórios com datas, inclua o dia da operação. Os links abrem os modelos editáveis.

| Nº | Relatório e modelo | Filtros adicionais | Origem no schema `padaria` | Como conferir |
|---|---|---|---|---|
| 01 | [Vendas por período](../src/main/reports/sales.jrxml) | Operador, situação, pagamento | `vw_vendas_resumo` | Escolha João Silva. Há duas vendas, uma delas cancelada. O total concluído é R$ 11,92. |
| 02 | [Vendas por operador](../src/main/reports/staff.jrxml) | Operador | `vw_pagamentos_resumo`, `venda`, `usuario` | Busque Silva. Há dois recebimentos e um líquido de R$ 11,92, após descontar o estorno. |
| 03 | [Vendas por produto](../src/main/reports/items.jrxml) | Produto, unidade | `vw_vendas_itens` | Selecione KG. O pão francês soma 0,350 kg e R$ 5,92. |
| 04 | [Vendas por categoria atual](../src/main/reports/category.jrxml) | Categoria | `vw_vendas_itens`, `produto`, `categoria` | Filtre por Pães. Os dois itens pertencem à mesma venda e somam R$ 11,92. |
| 05 | [Pagamentos e estornos](../src/main/reports/payments.jrxml) | Pagamento, tipo | `vw_pagamentos_resumo` | Filtre por Pix e ESTORNO. O lançamento é de −R$ 3,00. Sem filtros, o líquido é R$ 11,92. |
| 06 | [Mais vendidos por unidade](../src/main/reports/best.jrxml) | Unidade, máximo por unidade | `vw_vendas_itens` | Informe 1 e mantenha todas as unidades. Há um líder em KG e outro em UN. O máximo aceita de 1 a 99999. |
| 07 | [Estoque atual](../src/main/reports/stock.jrxml) | Produto, categoria, unidade. Sem datas | `vw_estoque_atual` | Escolha Pães. O saldo é 2,65 kg de pão francês e 8 unidades de pão de queijo. |
| 08 | [Reposição de estoque](../src/main/reports/low.jrxml) | Produto, categoria. Sem datas | `vw_estoque_atual` | Filtre por Pães. Só FR01 precisa de reposição, com 2,65 kg e mínimo de 3 kg. |
| 09 | [Movimentações de estoque](../src/main/reports/movements.jrxml) | Produto, tipo, responsável | `vw_movimentacoes_estoque` | Selecione ESTORNO_VENDA. Uma unidade de pão de queijo voltou ao saldo. Saídas recebem sinal negativo. |
| 10 | [Perdas e vencimentos](../src/main/reports/losses.jrxml) | Produto, motivo | `vw_movimentacoes_estoque` | Busque forno no motivo. A perda é de 0,25 kg e aparece como quantidade absoluta. |
| 11 | [Entradas por fornecedor](../src/main/reports/receipts.jrxml) | Fornecedor, documento | `vw_entradas_fornecedor` | Pesquise Moinho e 045. A entrada NF-045 foi confirmada por R$ 6,88. |
| 12 | [Abertura e fechamento](../src/main/reports/shifts.jrxml) | Caixa, operador | `vw_fechamento_caixa` | Busque Caixa 01. Para R$ 100,00 iniciais foram esperados R$ 111,92 e contados R$ 110,92. |
| 13 | [Divergências de caixa](../src/main/reports/differences.jrxml) | Caixa, operador | `vw_fechamento_caixa` | Busque João. A diferença é −R$ 1,00 e a justificativa é “Falta de um real”. |
| 14 | [Cancelamentos](../src/main/reports/cancellations.jrxml) | Situação, solicitante, autorizador | `vw_cancelamentos` | Use CONCLUIDO e solicitante João. Ana autorizou um estorno de R$ 3,00. |
| 15 | [Histórico de preços](../src/main/reports/prices.jrxml) | Produto, responsável | `vw_historico_precos` | Busque francês. O preço passou de R$ 16,90 para R$ 17,25. A venda original mantém seu preço. |
| 16 | [Auditoria](../src/main/reports/audit.jrxml) | Usuário, módulo, ação, resultado | `auditoria`, `usuario` | Digite LOGIN no campo Ação. Aparecem os acessos de admin e joao. Use GERAR_PDF para conferir gerações posteriores. |
| 17 | [Compras por cliente](../src/main/reports/customers.jrxml) | Cliente, situação | `vw_vendas_resumo` | Busque Lívia. Há uma compra de R$ 11,92 e outra cancelada de R$ 3,00. Somente a primeira entra no total. |

### Como interpretar os valores

- Vendas por período e compras por cliente usam a data da venda e exibem a situação atual. O resumo soma só as concluídas. Os relatórios por item e categoria e o ranking excluem vendas canceladas. A categoria é a atual e a unidade é a registrada na venda.
- Vendas por operador contam recebimentos. O líquido por operador e por forma de pagamento usa a data de confirmação de cada lançamento. Um estorno pode cair em período distinto da venda original. O relatório de cancelamentos usa a data de solicitação.
- Abertura e fechamento usa a data de abertura. Divergências usa a de fechamento e só mostra diferenças não nulas e diferentes de zero. Pix e cartão não alteram o dinheiro esperado na gaveta.
- As entradas utilizam o custo de recebimento e a data da entrada. Estoque e perdas mantêm totais separados por unidade. Preços usam o início da vigência. Eventos de estoque e de auditoria usam a data de registro.

## Manutenção no Jaspersoft Studio

1. Abra o arquivo em [src/main/reports](../src/main/reports) com Jaspersoft Studio 7.1.1. Mantenha o formato JRXML da série 7 e as fontes DejaVu. Não grave conexões ou credenciais no modelo.
2. O [ReportRepository](../src/main/java/br/com/padaria3irmaos/repository/ReportRepository.java) consulta as visões da migração V6 com parâmetros JDBC. A classe [ReportService](../src/main/java/br/com/padaria3irmaos/service/ReportService.java) aplica as permissões, os filtros e os resumos. Cada linha chega ao Jasper como um mapa tipado em `JRMapCollectionDataSource`. Os aliases SQL devem corresponder aos campos do JRXML, na ordem dos cabeçalhos da prévia.
3. [JasperReportEngine](../src/main/java/br/com/padaria3irmaos/report/JasperReportEngine.java) fornece `LOGO`, `EMISSAO`, `RESPONSAVEL`, `FILTROS` e `RESUMO`, o idioma pt-BR e o fuso de São Paulo. O Studio permite editar o layout. Para conferir os valores da aplicação, rode o teste com dados fictícios, pois o JRXML não contém consulta independente.
4. Salve o JRXML e execute `mvn clean process-resources`. O plugin JasperReports 7.1.1 gera os arquivos em `target/classes/reports`. Repita o teste de integração e abra o PDF alterado. Para iniciar pela IDE, execute a fase Maven `process-resources` antes de abrir `App` ou use `javafx:run`.
5. Versione o JRXML e as alterações de código e teste correspondentes. Os arquivos compilados, documentos da loja e exemplos gerados ficam fora do Git.

## Verificação automatizada

[ReportIntegrationTest](../src/test/java/br/com/padaria3irmaos/ReportIntegrationTest.java) compara prévias e PDFs reabertos pelo PDFBox, valida os filtros combinados, nega exportação ao operador e testa resultado vazio, entradas inválidas, falha de gravação e uma auditoria de 1.001 linhas. [DesktopTest](../src/test/java/br/com/padaria3irmaos/DesktopTest.java) conclui uma venda, consulta a prévia e aguarda a imagem da página no visualizador.
