# Dineiro — Documento de Especificação do MVP (Spec-Driven Development)

## Como ler este documento

O documento é dividido em duas grandes partes:

- **Functional Specification** (Partes I e II): o que o sistema faz e as regras de negócio — **sem dependência de tecnologia**.
- **Technical Constraints / ADR** (Parte III): decisões técnicas como constraints formais e Architecture Decision Records (ADRs).

O documento também é separado em **três níveis**:

| Nível | Onde | O que contém | Depende de tecnologia? |
| --- | --- | --- | --- |
| **Produto** | Parte I (Functional Spec) | O que o usuário consegue fazer (capacidades, prioridades, qualidades observáveis) | Não |
| **Domínio** | Parte II (Functional Spec) | Regras de negócio, invariantes e contratos (fórmulas, validações, modelo de dados, API) | **Não** — regra de negócio não depende da tecnologia; é possível trocar Spring/React depois sem mudar o contrato do domínio |
| **Implementação** | Parte III (Technical Constraints / ADR) | Constraints de tecnologia e Architecture Decision Records (ADRs) | Sim |

---

# PARTE I — FUNCTIONAL SPECIFICATION · NÍVEL PRODUTO (o que o usuário consegue fazer)

### 1. Visão Geral

#### 1.1. Nome do Projeto

**Dineiro**

#### 1.2. Problema Central (Core Problem)

Pessoas físicas possuem dinheiro fragmentado em múltiplas contas (bancos, carteiras físicas, cripto, etc.) e compromissos financeiros recorrentes. O controle manual em planilhas é suscetível a erros e não oferece uma **projeção automática de saldo futuro**. Aplicativos prontos engessam a personalização e a mobilidade, além de não permitirem que o usuário escolha a interface.

#### 1.3. Proposta de Valor Única (UVP)

**"Seu dinheiro, suas regras, sua interface."**
Unifica o patrimônio em múltiplas "carteiras", permite lançamentos com origens/destinos flexíveis e oferece um motor de previsão baseado em transações recorrentes. Back-end 100% desacoplado com API REST documentada.

#### 1.4. Persona (MVP)

- **Nome**: João (usuário inicial).
- **Objetivo**: Prever saldo futuro para decisões de compra.
- **Dores**: Esquece lançamentos recorrentes; não confia em saldos fragmentados.

### 2. Requisitos de Produto (RF)

| ID | O que o usuário consegue fazer | Prioridade | Regras detalhadas em |
| --- | --- | --- | --- |
| **RF01** | Gerenciar carteiras (contas): criar, editar e excluir contas com **nome** (único), **saldo inicial**, **moeda** e **cor** opcional (para gráficos). | Must-have | Domínio 4.4, 4.9 |
| **RF02** | Gerenciar contrapartes (origens/destinos salvos): criar, editar e excluir entidades externas para reutilização (ex: "Empresa XP"). | Should-have | Domínio 4.8, 4.9 |
| **RF03** | Adicionar transação avulsa (entrada, saída ou transferência) com valor, tipo, data (passada ou futura), categoria e moeda; origem e destino podem ser **carteira interna** ou **texto livre**. | Must-have | Domínio 4.1 |
| **RF04** | Gerenciar categorias: criar, editar e excluir categorias (nome + cor), em quantidade livre. | Must-have | Domínio 4.9 |
| **RF05** | Criar transações recorrentes com valor, tipo, categoria, moeda, início/fim, intervalo, confirmação automática e (opcional) último dia do mês; acompanhar a projeção e confirmar/ignorar ocorrências. | Must-have | Domínio 4.6, 4.7, 4.9 |
| **RF06** | Consultar o histórico de transações (avulsas + confirmadas) com paginação e filtros por data, categoria, carteira, contraparte e texto livre. | Should-have | Contrato da API (6) |
| **RF07** | Ver o dashboard de previsão (forecast): gráfico de linha da evolução do saldo total, do dia atual até +X dias, em moeda base única; simular **confirmar/ignorar** ocorrências sem persistir nada. | Must-have | Domínio 4.2, 4.4, 4.5 |
| **RF08** | Usar o aplicativo sem login (single-user local), com o banco de dados na máquina do usuário; a arquitetura prevê ativar autenticação futuramente sem quebrar o front-end. | Nice-to-have | Implementação 8.5 |

> **Nota:** o antigo RF09 ("Injeção de Dependência do Front-end") era uma decisão de implementação — foi movido para a Parte III (seções 8.5 e 8.6).

### 3. Requisitos Não Funcionais (Nível Produto)

| ID | Requisito | Detalhamento |
| :-- | :-- | :-- |
| **RNF01** | **Arquitetura Desacoplada** | Back-end NUNCA depende de front-end. API REST JSON puro. |
| **RNF02** | **Portabilidade de Execução** | O sistema roda integralmente na máquina do usuário (single-user) ou em servidor, **sem mudar o contrato da API**. (Detalhes de banco/driver na Parte III, seções 8.1 e 8.3.) |
| **RNF03** | **Performance de Previsão** | Calcular 5 anos (1.825 dias) com 300 transações recorrentes em < 300ms. |
| **RNF05** | **Modelagem de Moedas** | Suportar diferentes moedas, **sem conversão automática** no MVP; a taxa de câmbio pertence à **moeda**, não à conta; consolidar o saldo total na moeda base; exibir alerta para moeda sem taxa. (Domínio 4.4.) |
| **RNF06** | **Persistência dos Dados** | Os dados não se perdem ao fechar o aplicativo/aba — a persistência vive no back-end (nunca no navegador). (Implementação 8.5.) |

> **Nota:** o RNF04 (documentação da API) virou uma constraint de implementação — ver Parte III, seção 8.1 (ex-RNF04).

---

# PARTE II — FUNCTIONAL SPECIFICATION · NÍVEL DOMÍNIO (regras de negócio e invariantes)

> As regras desta parte **não dependem de tecnologia**: não há menção a linguagens, frameworks ou bibliotecas. Trocar a stack de implementação não altera este contrato.

### 4. Regras de Domínio

#### 4.1. Tipos de Transação — Semântica Fechada (RF03)

**Campos de uma transação avulsa:** `valor` (Decimal), `tipo` (`INCOME`/`EXPENSE`/`TRANSFER`), `data` (qualquer data passada ou futura), `categoria`, `moeda` (opcional; se vazio, herda a moeda da carteira de **origem** — em `TRANSFER`, o `value` é sempre expresso na moeda da conta de origem), `origem` e `destino`.

**Lógica de Origem/Destino:**

- O usuário pode selecionar uma **Carteira Interna** OU digitar um **Texto Livre** para o campo *Origem*. O mesmo vale para o *Destino*.

**Validações (HTTP 400):**

- Se `INCOME`: obrigatoriamente o *Destino* deve ser uma Carteira Interna.
- Se `EXPENSE`: obrigatoriamente a *Origem* deve ser Interna.
- Se `TRANSFER`: obrigatoriamente *Origem* E *Destino* devem ser Carteiras Internas e **distintas entre si**.
- Em caso de violação, o sistema retornará:

```json
{ "error": "Para transações do tipo EXPENSE, a Origem deve ser uma conta interna.", "field": "sourceAccountId" }
```

```json
{ "error": "Para transações do tipo TRANSFER, Origem e Destino devem ser contas internas e distintas.", "field": "sourceAccountId" }
```

**Semântica fechada dos tipos de transação:**

| Tipo | Semântica | Regra de Origem/Destino |
| --- | --- | --- |
| `INCOME` | Entrada: dinheiro entra na carteira vindo de uma origem externa (ex: salário) | `destination_account_id` obrigatório (Carteira Interna); origem pode ser contraparte ou texto livre |
| `EXPENSE` | Saída: dinheiro sai da carteira para um destino externo (ex: compra) | `source_account_id` obrigatório (Carteira Interna); destino pode ser contraparte ou texto livre |
| `TRANSFER` | Movimentação entre duas Carteiras Internas: debita a origem e credita o destino. **Não altera o patrimônio total** (net zero) | `source_account_id` e `destination_account_id` obrigatórios, ambos Carteiras Internas e distintos |

**Transferência entre moedas diferentes** (ex: USD → BRL): permitida no MVP.

- O campo `value` é sempre expresso na moeda da conta de **origem**.
- Conversão: `valor_base = value × taxa(moeda_origem)`; `valor_destino = valor_base ÷ taxa(moeda_destino)`, onde `taxa(m)` é o `exchange_rate_to_base` da moeda `m` (ver Domínio 4.4).
- Se alguma moeda envolvida não tiver taxa definida, a criação da transferência é **recusada com HTTP 400** — diferentemente do fallback 1:1 usado no forecast (Domínio 4.5), aqui há movimento real de saldo e o fallback corromperia os saldos das contas.

**Regra de preenchimento (Contraparte vs Texto Livre):**

- Se o usuário selecionar uma **Contraparte salva** (RF02), o sistema **populará ambos** os campos: o `counterparty_id` (FK) **E** o respectivo campo de texto livre (`source_custom` ou `destination_custom`) com o nome da contraparte. Isso garante que a busca por "texto livre" sempre encontre a transação, mesmo que a contraparte seja deletada no futuro.
- Se o usuário digitar um texto livre sem associar a uma contraparte salva, a FK `counterparty_id` fica nula, e apenas o campo de texto é preenchido.

#### 4.2. Saldo e Integridade — Invariante por Conta (KPI 03)

Para **cada conta**, o saldo deve ser derivável deterministicamente de:

`balance(conta) = initial_balance(conta) + Σ (movimentos que impactam aquela conta)`

Onde cada transação **confirmada** contribui exatamente uma vez **por conta afetada**:

- `INCOME`: `+value` na conta destino;
- `EXPENSE`: `−value` na conta origem;
- `TRANSFER`: `−value` na conta origem e `+valor_convertido` na conta destino (quando as moedas diferem, aplica-se a conversão do Domínio 4.1).

**Por que não somar todas as transações globalmente:** uma transferência (−100 na conta A, +100 na conta B) não altera o patrimônio total; o somatório global de transações geraria dupla contagem. O saldo é, portanto, um invariante **por conta** (saldo inicial + movimentos que impactam aquela conta), nunca um somatório global de transações. Transações **futuras** ou **não confirmadas** não entram no cálculo.

A implementação do cache `balance` segue as regras do **Domínio 4.3**.

#### 4.3. Cache de Saldo (`balance`) — Regras de Recálculo

**O que é:** `ACCOUNT.balance` é um **cache persistido**, gerenciado **exclusivamente pela camada de serviço**. Nunca é editado diretamente pelo usuário; é sempre derivado pela fórmula do Domínio 4.2.

**Regras:**

1. **Escopo do cálculo**: o saldo considera somente transações **confirmadas** com `date <= hoje`. **Transações futuras** (confirmadas ou não) e **transações não confirmadas** (mesmo com data passada) **não** afetam o saldo. Transações confirmadas com data futura entram no saldo apenas quando a data chegar (via recálculo) e aparecem no forecast no dia correspondente (Domínio 4.5).
2. **Transferência é uma entidade com dois lados**: uma `TRANSFER` é um único registro com dois lados (origem e destino). Ao persistir, os dois impactos são aplicados **atomicamente**: `−value` na origem e `+valor_convertido` no destino (mesmo valor quando as moedas são iguais).
3. **Quando recalcular** — o recálculo é disparado **após** cada operação de escrita (create/update/delete) que afete saldo:
   - **Criar transação**: recalcula a(s) conta(s) afetada(s) — 1 para `INCOME`/`EXPENSE`, 2 para `TRANSFER`.
   - **Editar transação**: recalcula a **união** das contas afetadas pela versão **anterior** e pela **nova** versão. Exemplos: trocar a conta de uma transação (A → B) recalcula A e B; trocar `EXPENSE` por `TRANSFER` recalcula a conta antiga e as duas novas; mudar a data de passada para futura recalcula a(s) conta(s) afetadas (a transação sai do saldo); mudar o valor recalcula a(s) conta(s) afetadas.
   - **Deletar transação**: recalcula a(s) conta(s) afetadas — 2 no caso de `TRANSFER`.
   - **Confirmar/desconfirmar** instância de template (Domínio 4.7): equivale a criar/deletar transação (regras acima).
   - **Editar `initial_balance`** de uma conta: recalcula a própria conta.
4. **Cálculo do zero (não incremental)**: o recálculo refaz a soma **do zero** para cada conta: `balance = initial_balance + Σ impactos de transações confirmadas com date <= hoje`. Não é um delta incremental — evita a deriva de erros acumulados.
5. **Atomicidade**: o create/update/delete da transação **e** o recálculo das contas afetadas ocorrem na **mesma transação de banco** (commit/rollback conjunto). Nunca se observa estado intermediário com metade da transferência aplicada.
6. **Single-user**: no MVP o recálculo é síncrono e bloqueante no request; não há corrida entre usuários.
7. **Auditoria**: um endpoint de auditoria (ver Contrato da API, seção 6) recalcula **todas** as contas do zero (correção manual) e compara com a fórmula do Domínio 4.2.

#### 4.4. Moedas e Moeda Base — Configuração Persistente do Domínio

**Entidades:**

- `CURRENCY`: catálogo de moedas. Atributos: `code` (ISO 4217, único), `exchange_rate_to_base` (Decimal, taxa em relação à **moeda base atual**; pode ser nula enquanto o usuário não a definir).
- `APP_SETTINGS`: configuração singleton do aplicativo, com `base_currency` (ex: BRL). **A moeda base é uma configuração persistente do domínio** — não é um estado efêmero do front-end.

**Regras:**

1. A taxa de câmbio pertence à **moeda** (`CURRENCY.exchange_rate_to_base`), nunca à conta. A conta apenas referencia sua moeda (`currency_id`).
2. A moeda base (`APP_SETTINGS.base_currency`) pode ser alterada pelo usuário a qualquer momento. Ao trocar a base de `B` para `B'`:
   - Exige-se que a taxa de `B'` esteja definida (`CURRENCY.exchange_rate_to_base` de `B'` não nula); caso contrário, a troca é **recusada (HTTP 400)** com mensagem clara (ex: "Defina a taxa da moeda B' antes de torná-la a moeda base").
   - Recalculam-se **todas** as taxas: `nova_taxa(m) = taxa(m) ÷ taxa(B')` para toda moeda `m`; em especial `nova_taxa(B') = 1`.
3. `CURRENCY.exchange_rate_to_base` é sempre interpretada **em relação à moeda base atual** de `APP_SETTINGS`. Após a troca de base (regra 2), os valores persistidos são os recalculados, de modo que o nome do campo continua semanticamente correto.
4. Moeda sem taxa definida: **alerta amarelo** no forecast (fallback 1:1, Domínio 4.5) e **bloqueio (HTTP 400)** de transferências que envolvam essa moeda (Domínio 4.1).
5. Nova moeda em primeiro uso: a linha `CURRENCY` é criada implicitamente (ex: primeira conta em USD) com taxa nula.

#### 4.5. Forecast — Invariantes e Regras de Cálculo (RF07)

**Período da projeção:**

- O período da previsão é o intervalo **fechado** `[data_início, data_fim]` — **ambas as datas inclusive**. Todas as transações com `date` dentro do intervalo, **incluindo a data final**, são consideradas no cálculo.
- `data_início` padrão: o dia atual (hoje). `data_fim` padrão: hoje + X dias (X configurável pelo usuário, ex: 365).

**Saldo inicial:**

- `saldo_inicial_forecast(conta) = balance(conta)` — o saldo atual (cache, Domínio 4.2/4.3) da conta **no momento da previsão**, que já inclui todas as transações confirmadas com `date <= hoje`.
- Transações confirmadas com data **futura** não estão no saldo inicial; elas entram na projeção no dia correspondente à sua data.

**Cálculo dia a dia (recursão determinística):**

- `saldo(conta, data_início − 1) = saldo_inicial_forecast(conta)`
- Para cada dia `d` de `data_início` até `data_fim` (inclusive): `saldo(conta, d) = saldo(conta, d − 1) + impacto_do_dia(conta, d)`
- `impacto_do_dia(conta, d)` = soma dos impactos de **todas** as transações com `date = d` que afetam a conta:
  - `INCOME` → `+value` na conta destino;
  - `EXPENSE` → `−value` na conta origem;
  - `TRANSFER` → `−value` na origem e `+valor_convertido` no destino (conversão do Domínio 4.1);
  - fontes: (a) transações avulsas **confirmadas** com `date = d`; (b) instâncias **em memória** de templates recorrentes (Domínio 4.6) cuja data de ocorrência é `d` (respeitando `start_date`, `end_date` e `interval` do template);
  - transações **não confirmadas** não entram no cálculo (exceto em simulação).
- **O saldo do dia é o saldo da conta APÓS todas as transações do dia** (estado de fim de dia). A ordem intradiária das transações não altera o resultado.

**Consolidação em moeda base:**

- `saldo_total(d) = Σ_conta ( saldo(conta, d) × taxa(moeda(conta)) )`, onde `taxa(m)` = `CURRENCY.exchange_rate_to_base` da moeda da conta (Domínio 4.4).
- Se alguma moeda envolvida não tiver taxa definida (`CURRENCY.exchange_rate_to_base` nula): **alerta amarelo** ("Moeda XYZ sem taxa de conversão definida") e fallback 1:1 apenas para aquela moeda, com o aviso de que o cálculo está incorreto.

**Invariantes do Forecast:**

1. A leitura do forecast é **idempotente e sem efeitos colaterais** — a projeção **nunca persiste dados** (Domínio 4.6).
2. Transferências (`TRANSFER`) não alteram `saldo_total(d)` (net zero), mas alteram os saldos individuais das contas no dia.
3. Para `d = hoje`, `saldo_total(d)` deve coincidir com o saldo real consolidado (KPI 02, margem de erro < 2%).
4. A data final do período é **inclusiva**: transações com `date = data_fim` são contabilizadas.
5. A simulação de **confirmar/ignorar** instâncias pendentes altera apenas o resultado exibido, nunca o estado persistido.

#### 4.6. Recorrência — Modelo e Regras de Calendário (RF05)

**Modelo derivado da transação:** o template usa a **mesma estrutura de Origem/Destino de uma transação avulsa** (Domínio 4.1): `source_account_id`, `destination_account_id`, `source_custom`, `destination_custom` e `counterparty_id`, com as **mesmas validações por tipo** (INCOME exige `destination_account_id` interno; EXPENSE exige `source_account_id` interno; TRANSFER exige ambos, distintos). Uma instância gerada — na projeção ou na confirmação — **herda todos esses campos do template**. O template não é uma estrutura conceitualmente diferente da transação, e sim um "molde" dela.

**Atributos do template:** `valor`, `tipo` (`INCOME`/`EXPENSE`/`TRANSFER`), `categoria`, `moeda`, `data de início`, `data de fim` (opcional), `intervalo` (Diário, Semanal, Mensal, Anual), `autoConfirm` e o campo opcional `lastDayOfMonth` (recorrência mensal sempre no último dia do mês).

**Comportamento (Projeção):**

- Estas transações **NÃO** geram registros no histórico automaticamente (camada de projeção).
- Ao calcular a previsão (Domínio 4.5), o sistema gera instâncias futuras **em memória** e as exibe com um flag `willBeAutoConfirmed` (baseado no campo `autoConfirm` do template).
- A confirmação automática (`autoConfirm`) segue as regras do **Domínio 4.7**.
- Se `false` (ou como forma de antecipar), o usuário confirma manualmente pela interface ou via endpoint sob demanda (ver Contrato da API, seção 6).
- **A projeção NUNCA persiste dados**, garantindo que o endpoint de leitura seja idempotente e sem efeitos colaterais. Exclusão de recorrências (escopo: ocorrência específica, esta e futuras, ou toda a série): ver **Domínio 4.9**.

**Geração de ocorrências:**

1. Ocorrências são geradas a partir de `start_date`, avançando pelo `interval` (`DAILY`, `WEEKLY`, `MONTHLY`, `YEARLY`).
2. **Preferência por quantidade**: o usuário deve preferencialmente definir a recorrência por **quantidade de tempo** (ex: "12 meses", "52 semanas") em vez de uma data final exata. O campo `end_date` é opcional.
3. **`end_date` exclusiva**: se o usuário definir uma data final exata e ela cair **no meio de um intervalo**, a última ocorrência gerada é a **anterior** a `end_date` — ocorrências em ou após `end_date` não são geradas. (Se também houver quantidade definida, vale o limite que ocorrer primeiro.)
4. **Modo "último dia do mês"**: o template pode ativar `lastDayOfMonth` (aplicável a `MONTHLY`). Nesse modo, todas as ocorrências caem no **último dia** do mês correspondente (ex: 31/01, 28/02, 31/03), independentemente do dia de início.

**Casos de calendário (MONTHLY e YEARLY):**

- **31/01 → fevereiro**: mês de destino sem o dia 31 → a ocorrência cai no **último dia** do mês de destino (28/02 ou 29/02).
- **29/02 → ano não bissexto**: a ocorrência cai em **28/02** (nunca avança para 01/03).
- **Início em 30 ou 31**: em meses com 31 dias mantém o dia 30/31; em meses com 30 dias, 31 → dia 30; em fevereiro, 30/31 → 28/02 ou 29/02.
- **YEARLY**: aplicam-se as mesmas regras de clamping (ex: recorrência anual em 29/02 cai em 28/02 nos anos não bissextos).
- **DAILY / WEEKLY**: não há clamping de calendário (WEEKLY mantém o mesmo dia da semana de `start_date`).

**Determinismo:** todas as regras acima são determinísticas e independentes de fuso horário/localização — duas execuções com os mesmos dados produzem exatamente as mesmas datas.

#### 4.7. Confirmação Automática (`autoConfirm`)

**Decisão:** no MVP **não existe processo agendado contínuo**. A confirmação automática é feita por **catch-up na inicialização**.

**Regras:**

1. **Catch-up na inicialização**: ao iniciar, o sistema localiza templates com `autoConfirm = true` e gera as ocorrências com data de ocorrência `<= hoje` que ainda não viraram transações confirmadas, criando os registros reais (`is_confirmed = true`) e atualizando os saldos (Domínio 4.3). O processo é **idempotente**: ocorrências já confirmadas não são recriadas.
2. **Por que não agendamento contínuo no MVP**: exigiria um processo rodando continuamente; com app fechado, computador desligado ou processo parado, as confirmações seriam perdidas. O catch-up na inicialização garante que nenhuma confirmação pendente se perca — ela apenas acontece na próxima execução.
3. **Confirmação sob demanda**: um endpoint específico (ver Contrato da API, seção 6) confirma manualmente uma ocorrência específica (ou todas as vencidas) de um template — útil também para `autoConfirm = true` quando o usuário quer antecipar.
4. **App ficou dias sem abrir**: na próxima inicialização, **todas** as ocorrências vencidas desde a última execução são confirmadas de uma vez (uma transação por ocorrência). Não há limite de "janela" no MVP.
5. **Projeção nunca persiste** (Domínio 4.6): a leitura do forecast não confirma nada — a confirmação só ocorre via catch-up na inicialização ou endpoint explícito.

#### 4.8. Conta (`ACCOUNT`) vs Contraparte (`COUNTERPARTY`)

**Definições:**

- **Account = onde o dinheiro está.** Carteira, conta bancária, caixa físico ou investimento que o usuário acompanha como patrimônio. Possui saldo (cache, Domínio 4.2), moeda e participa do forecast.
- **Counterparty = com quem/qual entidade ocorreu a operação.** Pessoa, empresa ou instituição **externa** — o outro lado de uma transação (ex: "Empresa XP", "Mercado", "João"). A contraparte **nunca** guarda dinheiro rastreado pelo aplicativo.

**Regras:**

1. Se o usuário acompanha dinheiro em uma instituição, ela é uma **Conta** (ex: "Banco Inter" como carteira com saldo).
2. Se a entidade é apenas o outro lado de uma operação, ela é uma **Contraparte** (ex: "Empresa XP" como origem de salário ou destino de compra).
3. O usuário decide pelo papel: se quer ver o saldo daquela entidade no patrimônio/forecast → **Conta**; se é apenas o outro lado de operações → **Contraparte**. Transferências entre carteiras são `TRANSFER` entre contas — nunca usam contrapartes.
4. `COUNTERPARTY` **não possui tipo** `INTERNAL/EXTERNAL`: toda contraparte é, por definição, externa. Entidades internas são representadas exclusivamente por `ACCOUNT`.

#### 4.9. Regras de Exclusão

**Filosofia geral:** toda exclusão de entidade com relacionamentos exige uma decisão **explícita do usuário** entre **exclusão lógica** (a entidade some da interface, mas os dados relacionados são preservados) e **exclusão física** (a entidade e os dados relacionados são removidos de verdade, com recálculo de saldos — Domínio 4.3). A interface sempre informa a quantidade de registros afetados antes de confirmar.

**Por entidade:**

1. **Categoria**: exclusão **física** direta, sem diálogo adicional. Transações que a referenciam passam a apontar para a categoria padrão **"Outra"** (criada automaticamente no primeiro uso; nunca deletável). **Templates recorrentes que a referenciam também passam a apontar para "Outra"** — as ocorrências futuras continuam sendo geradas, apenas com a categoria padrão. Nenhuma transação é excluída.
2. **Conta**:
   - Sem transações: exclusão física direta.
   - Com histórico: o usuário escolhe entre:
     - **Lógica**: a conta fica **inativa** — some das listas e gráficos, mantém transações e saldo persistidos, fica **fora do saldo total e do forecast**; pode ser reativada ou incluída via filtro explícito ("incluir inativas").
     - **Física**: exclui a conta **e todas as transações** em que ela é origem ou destino, recalculando os saldos de **todas** as demais contas afetadas (Domínio 4.3).
3. **Contraparte**:
   - Nunca usada: exclusão física direta.
   - Usada anteriormente: o usuário escolhe entre:
     - **Lógica**: a contraparte fica **inativa** (some da interface). As transações **e os templates recorrentes** permanecem intactos — a busca por texto livre continua encontrando-os porque `source_custom`/`destination_custom` foram preenchidos na criação (Domínio 4.1); a FK `counterparty_id` permanece apontando para a contraparte inativa, então a busca por contraparte segue funcionando (inclusive nos templates).
     - **Física**: exclui a contraparte **e todas as transações** que a referenciam, recalculando os saldos (Domínio 4.3). **Templates recorrentes que a referenciam têm a FK `counterparty_id` anulada** (o texto livre `_custom` permanece, então as ocorrências futuras continuam sendo geradas, apenas sem contraparte vinculada).
4. **Recorrência (template)** — a exclusão de ocorrências é sempre física; o usuário escolhe o escopo:
   - **Apenas esta ocorrência**: a ocorrência da data selecionada é excluída — se já confirmada, a transação é deletada (recálculo de saldos); se ainda não confirmada, é descartada. Em ambos os casos, a data é registrada em `SKIPPED_OCCURRENCE` para que a ocorrência **nunca** seja regenerada ou confirmada (nem pelo catch-up do Domínio 4.7).
   - **Esta e as futuras**: a ocorrência atual e todas as posteriores são excluídas (transações confirmadas deletadas com recálculo; projeções descartadas) e a série é **encerrada**: o template recebe `end_date` = dia anterior à data da ocorrência excluída.
   - **Todas da série**: exclui fisicamente o template **e todas** as transações confirmadas geradas por ele (recálculo de saldos); nenhuma ocorrência futura é gerada.
5. **Consistência**: a mesma decisão (lógica vs física; escopo da série) é oferecida em **todos** os pontos de exclusão do sistema — nunca há exclusão silenciosa de transações.

### 5. Modelagem de Dados (Entidades Principais)

```mermaid
erDiagram
    ACCOUNT ||--o{ TRANSACTION : "source/target"
    ACCOUNT {
        uuid id PK
        string name
        decimal balance "CACHE (calculado via serviço)"
        decimal initial_balance "Saldo inicial informado pelo usuário"
        uuid currency_id FK "Moeda da conta (CURRENCY)"
        string color
        datetime created_at
    }
    CURRENCY {
        uuid id PK
        string code "Código ISO 4217 (ex: BRL, USD, EUR) - único"
        decimal exchange_rate_to_base "Taxa em relação à moeda base atual (pode ser nula)"
        datetime updated_at
    }
    APP_SETTINGS {
        uuid id PK
        string base_currency "Moeda base para consolidação (ex: BRL)"
        datetime updated_at
    }
    ACCOUNT }o--|| CURRENCY : "moeda"
    CATEGORY ||--o{ TRANSACTION : "categorizes"
    CATEGORY {
        uuid id PK
        string name
        string color
    }
    COUNTERPARTY ||--o{ TRANSACTION : "appears_in"
    COUNTERPARTY {
        uuid id PK
        string name "Com quem/qual entidade ocorreu a operação (entidade externa)"
    }
    RECURRING_TEMPLATE {
        uuid id PK
        decimal value
        enum type "INCOME, EXPENSE, TRANSFER"
        date start_date
        date end_date
        enum interval "DAILY, WEEKLY, MONTHLY, YEARLY"
        boolean auto_confirm
        boolean last_day_of_month "Se true e interval=MONTHLY, ocorre sempre no último dia do mês"
        string currency
        string source_custom "Texto livre (sempre populado, mesmo com contraparte salva)"
        string destination_custom "Texto livre (sempre populado, mesmo com contraparte salva)"
        uuid source_account_id FK "Pode ser nulo"
        uuid destination_account_id FK "Pode ser nulo"
        uuid category_id FK
        uuid counterparty_id FK
    }
    ACCOUNT ||--o{ RECURRING_TEMPLATE : "source/target"
    CATEGORY ||--o{ RECURRING_TEMPLATE : "categorizes"
    COUNTERPARTY ||--o{ RECURRING_TEMPLATE : "appears_in"
    RECURRING_TEMPLATE ||--o{ SKIPPED_OCCURRENCE : "ignora"
    SKIPPED_OCCURRENCE {
        uuid id PK
        uuid template_id FK
        date occurrence_date "Ocorrência ignorada/excluída - nunca regenerada nem confirmada"
    }
    TRANSACTION {
        uuid id PK
        decimal value
        enum type "INCOME, EXPENSE, TRANSFER"
        date date
        string currency
        string source_custom "Texto livre (sempre populado, mesmo com contraparte salva)"
        string destination_custom "Texto livre (sempre populado, mesmo com contraparte salva)"
        uuid source_account_id FK "Pode ser nulo"
        uuid destination_account_id FK "Pode ser nulo"
        uuid category_id FK
        uuid counterparty_id FK "Opcional, ligação com contraparte salva"
        boolean is_confirmed
        datetime created_at
    }
```

### 6. Contrato da API REST

**Convenções gerais:**

- Base URL: `/api`. Formato: JSON (`application/json`), UTF-8.
- IDs: UUID. Datas: ISO-8601 (`yyyy-MM-dd`). Datas-hora: ISO-8601 com timezone (`yyyy-MM-dd'T'HH:mm:ssXXX`).
- Valores monetários (`value`, `balance`, `initial_balance`, `exchange_rate_to_base`): serializados como **string decimal** (ex: `"150.75"`) para evitar perda de precisão de ponto flutuante.
- **Erros**: envelope JSON consistente, sempre com `code` (máquina-legível) e, quando aplicável, `field`:
  ```json
  { "error": "Para transações do tipo EXPENSE, a Origem deve ser uma conta interna.", "field": "sourceAccountId", "code": "INVALID_SOURCE_ACCOUNT" }
  ```
  - `400` — validação/regra de negócio violada; `404` — recurso inexistente; `409` — violação de unicidade (ex: nome duplicado).
- **Paginação**: query params `page` (1-based, default 1), `size` (default 20, máx 100), `sort` (ex: `date,desc`). Resposta em envelope:
  ```json
  { "items": [ ... ], "page": 1, "size": 20, "totalItems": 345, "totalPages": 18 }
  ```
- **Ordenação padrão** de transações: `date desc, createdAt desc`.
- **Filtros de transações (RF06)**: `dateFrom`, `dateTo`, `categoryId`, `accountId`, `counterpartyId` e `q` (texto livre — busca em `source_custom`, `destination_custom` e nome da contraparte).
- **Idempotência**: escritas (POST) aceitam o header `Idempotency-Key` (UUID) — reenvio da mesma chave retorna o recurso já criado (200) sem duplicar. A leitura do forecast e o catch-up do Domínio 4.7 são idempotentes por construção.

**Endpoints:**

| Método | URL | Descrição | Respostas |
| --- | --- | --- | --- |
| POST | `/api/accounts` | Criar conta (RF01) | 201, 400, 409 |
| GET | `/api/accounts` | Listar contas ativas (`?includeInactive=true` para incluir inativas, Domínio 4.9) | 200 |
| GET | `/api/accounts/{id}` | Obter conta | 200, 404 |
| PUT | `/api/accounts/{id}` | Atualizar conta (mudar `initial_balance` dispara recálculo, Domínio 4.3) | 200, 400, 404, 409 |
| DELETE | `/api/accounts/{id}?mode=logical\|physical` | Excluir conta com histórico exige `mode` (Domínio 4.9) | 204, 400, 404 |
| POST | `/api/categories` | Criar categoria (RF04) | 201, 400, 409 |
| GET | `/api/categories` | Listar categorias | 200 |
| PUT / DELETE | `/api/categories/{id}` | Atualizar / excluir (exclusão reassina para "Outra", Domínio 4.9) | 200/204, 400, 404, 409 |
| POST | `/api/counterparties` | Criar contraparte (RF02) | 201, 400, 409 |
| GET | `/api/counterparties` | Listar (`?includeInactive=true` para inativas) | 200 |
| PUT / DELETE | `/api/counterparties/{id}?mode=logical\|physical` | Atualizar / excluir (Domínio 4.9) | 200/204, 400, 404, 409 |
| POST | `/api/transactions` | Criar transação (validações por tipo, Domínio 4.1) | 201, 400, 404 |
| GET | `/api/transactions` | Listar paginado com filtros (RF06) | 200 |
| PUT | `/api/transactions/{id}` | Atualizar (recálculo da união de contas, Domínio 4.3) | 200, 400, 404 |
| DELETE | `/api/transactions/{id}` | Excluir (recálculo de saldos, Domínio 4.3) | 204, 404 |
| POST | `/api/recurring-templates` | Criar template (RF05) | 201, 400, 404 |
| GET | `/api/recurring-templates` | Listar templates | 200 |
| PUT | `/api/recurring-templates/{id}` | Atualizar template | 200, 400, 404 |
| DELETE | `/api/recurring-templates/{id}?scope=occurrence\|series-from\|all&date=yyyy-MM-dd` | Excluir com escopo (Domínio 4.9) | 204, 400, 404 |
| POST | `/api/recurring-templates/{templateId}/confirm` | Confirmar sob demanda (Domínio 4.7); body opcional `{ "occurrenceDate": "yyyy-MM-dd" }` | 200, 400, 404 |
| GET | `/api/forecast?startDate&endDate` | Projeção (Domínio 4.5) — **idempotente, nunca persiste** | 200, 400 |
| GET | `/api/currencies` | Listar moedas | 200 |
| PUT | `/api/currencies/{code}` | Definir `exchange_rate_to_base` da moeda (Domínio 4.4) | 200, 400, 404 |
| GET / PUT | `/api/settings` | Obter/atualizar `APP_SETTINGS.base_currency` (troca recalcula taxas, Domínio 4.4) | 200, 400 |
| GET | `/api/accounts/recalc` | Auditoria: recalcular todos os saldos do zero (Domínio 4.2/4.3) | 200 |

**Exemplos:**

1. `POST /api/transactions` — transferência entre moedas (Domínio 4.1):
   ```json
   {
     "type": "TRANSFER",
     "value": "100.00",
     "currency": "USD",
     "date": "2025-09-01",
     "sourceAccountId": "11111111-1111-1111-1111-111111111111",
     "destinationAccountId": "22222222-2222-2222-2222-222222222222",
     "categoryId": null,
     "counterpartyId": null,
     "sourceCustom": null,
     "destinationCustom": null
   }
   ```
   → `201` (moedas diferentes: o back-end calcula e devolve `destinationValue`):
   ```json
   {
     "id": "33333333-3333-3333-3333-333333333333",
     "type": "TRANSFER",
     "value": "100.00",
     "currency": "USD",
     "destinationValue": "520.00",
     "destinationCurrency": "BRL",
     "date": "2025-09-01",
     "sourceAccountId": "11111111-1111-1111-1111-111111111111",
     "destinationAccountId": "22222222-2222-2222-2222-222222222222",
     "isConfirmed": true,
     "createdAt": "2025-08-24T10:00:00Z"
   }
   ```
2. `GET /api/transactions?page=2&size=20&dateFrom=2025-01-01&dateTo=2025-12-31&accountId=22222222-2222-2222-2222-222222222222&q=mercado&sort=date,desc` → `200`:
   ```json
   {
     "items": [ { "id": "...", "type": "EXPENSE", "value": "45.90", "date": "2025-03-10", "sourceCustom": "Mercado Central" } ],
     "page": 2, "size": 20, "totalItems": 345, "totalPages": 18
   }
   ```
3. `GET /api/forecast?startDate=2025-08-24&endDate=2026-08-24` → `200`:
   ```json
   {
     "baseCurrency": "BRL",
     "startDate": "2025-08-24",
     "endDate": "2026-08-24",
     "points": [ { "date": "2025-08-24", "totalBalance": "12500.00" }, { "date": "2025-08-25", "totalBalance": "12454.10" } ],
     "warnings": [ { "code": "MISSING_EXCHANGE_RATE", "currency": "EUR" } ]
   }
   ```
4. Erros:
   ```json
   { "error": "Conta não encontrada.", "code": "ACCOUNT_NOT_FOUND" }
   { "error": "Nome de conta já existe.", "code": "DUPLICATE_NAME", "field": "name" }
   ```

### 7. Indicadores-Chave de Performance (KPIs do Produto)

| ID | KPI | Métrica/Alvo | Método de Validação |
| --- | --- | --- | --- |
| **KPI 01** | **Performance do Forecast** | Calcular projeção para 5 anos (1.825 dias) com 300 transações recorrentes em **< 300ms**. | Teste de performance unitário no back-end. |
| **KPI 02** | **Precisão da Previsão** | Saldo projetado para o dia atual vs. saldo real consolidado no fim do dia. Margem de erro **< 2%**. (Validação manual/visual, pois depende de lançamentos feitos pelo usuário no dia). | Endpoint de auditoria **interno** (não exposto na API pública do MVP — seção 6) que calcula a diferença percentual diária (uso em testes manuais ou integração contínua). |
| **KPI 03** | **Integridade de Saldo** | Para **cada conta**, o saldo deve ser derivável deterministicamente de: `balance(conta) = initial_balance(conta) + Σ (movimentos que impactam aquela conta)`. Onde cada transação **confirmada** contribui exatamente uma vez **por conta afetada**: `INCOME` → `+value` no destino; `EXPENSE` → `−value` na origem; `TRANSFER` → `−value` na origem e `+valor_convertido` no destino (quando as moedas diferem, conversão do Domínio 4.1). **Por que não somar globalmente**: uma transferência não altera o patrimônio total — o somatório global geraria dupla contagem; o saldo é um invariante **por conta**. Transações **futuras** ou **não confirmadas** não entram no cálculo. | O campo `balance` é um **cache gerenciado exclusivamente pela camada de serviço**. Após cada create/update/delete, o recálculo refaz a soma **do zero** para **todas as contas afetadas** (duas no caso de `TRANSFER`). Endpoint de auditoria (`/api/accounts/recalc`) disponível para correções manuais. Teste automatizado: para cada conta, comparar o `balance` persistido com o valor derivado da fórmula (zero divergência). Regras detalhadas do cache: ver **Domínio 4.3**. |

> O KPI 04 (agilidade de desenvolvimento — inicialização do back-end em < 8s) é uma métrica da **Implementação** e está na Parte III, seção 9.

---

# PARTE III — TECHNICAL CONSTRAINTS & ARCHITECTURE DECISION RECORD (ADR)

> Esta parte reúne as decisões de tecnologia como **constraints** e **ADRs**. Nenhuma regra de negócio depende dela: trocar qualquer item aqui não altera a Functional Specification (Partes I e II).

### 8. Constraints de Tecnologia (Technical Constraints)

#### 8.1. Stack do Back-end

| Camada | Tecnologia | Justificativa |
| --- | --- | --- |
| **Linguagem** | **Java 25 (LTS)** | Versão LTS mais recente com suporte até 2032. Oferece Virtual Threads (Project Loom) nativos, pattern matching avançado e excelente performance. |
| **Framework** | **Spring Boot 4.1.x** | Baseado no Spring Framework 7.0. Compatível com Jakarta EE 11, suporte "first-class" ao Java 25 e Virtual Threads, e DI nativa madura. |
| **ORM / Persistência** | **Spring Data JPA** + **Hibernate 7.x** + **Flyway** | Abstração robusta. Usaremos `hibernate-community-dialects` para o dialeto SQLite no perfil local, e `PostgreSQLDialect` no perfil de produção. |
| **Validação** | **Jakarta Validation 3.1** (com Hibernate Validator) | Padrão Jakarta EE 11, integrado ao Spring Boot 4.1. |
| **Documentação API** | **Springdoc OpenAPI 2.6.x** | Geração automática de Swagger/OpenAPI 3.1 para os endpoints (ex-RNF04; acessível em `/swagger-ui.html`). |
| **Gerenciamento** | **Gradle (Kotlin DSL)** | Gerenciamento claro e flexível, com build scripts tipados e melhor caching. |
| **Injeção de Dependência** | Spring IoC (injeção por construtor) | Nativo e robusto. |
| **Drivers JDBC** | SQLite: `org.xerial:sqlite-jdbc` (compatível com Java 25)  <br>PostgreSQL: `org.postgresql:postgresql` | Permitem a portabilidade local/server (RNF02). |

#### 8.2. Stack do Front-end (Primeiro - Web)

- **Framework**: React + TypeScript (Vite).
- **Estilização**: Tailwind CSS.
- **Gráficos**: Recharts.
- **Injeção de Dependência**: Context API + Zustand. Variável `VITE_BACKEND_MODE=local|remote` (define URL da API e comportamento de token; o front **sempre** usa a API — ver 8.5).
- **Persistência**: não existe banco no navegador — os dados vivem no back-end (SQLite local / PostgreSQL remoto, ver 8.5).

**Implementação do cliente HTTP (interceptor JWT condicional):**

```typescript
// api/client.ts
export const apiClient = axios.create({ baseURL: import.meta.env.VITE_API_URL });

// Interceptor JWT condicional
apiClient.interceptors.request.use((config) => {
  const mode = import.meta.env.VITE_BACKEND_MODE;
  if (mode === 'remote') {
    const token = localStorage.getItem('authToken');
    if (token) config.headers.Authorization = `Bearer ${token}`;
  }
  // Em modo 'local', não anexa token
  return config;
});
```

#### 8.3. Perfis de Ambiente

- `application-local.properties`: SQLite (`jdbc:sqlite:dineiro.db`), Hibernate DDL `update` ou com Flyway, logging detalhado.
- `application-prod.properties`: PostgreSQL (via variáveis de ambiente), com pool de conexões (HikariCP) otimizado.

#### 8.4. Estrutura do Projeto (Gradle)

```
dineiro-backend/
├── build.gradle.kts
├── settings.gradle.kts
├── src/
│   ├── main/
│   │   ├── java/
│   │   │   └── com/dineiro/
│   │   │       ├── DineiroApplication.java
│   │   │       ├── config/
│   │   │       ├── controller/
│   │   │       ├── service/
│   │   │       ├── repository/
│   │   │       └── entity/
│   │   └── resources/
│   │       ├── application.properties
│   │       ├── application-local.properties
│   │       ├── application-prod.properties
│   │       └── db/migration/
│   └── test/
│       └── java/
```

#### 8.5. Requisitos de Implementação (ex-RF09, ex-RF08 e Arquitetura Local)

**Fonte de Verdade Única (Arquitetura Local):** no uso normal do MVP (single-user, máquina do usuário), a **fonte de verdade é o banco SQLite**, acessado via API Spring Boot. O front-end **sempre conversa com a API** — inclusive localmente. Não existe camada de persistência no navegador (IndexedDB/Dexie foi removida da arquitetura).

Consequências:

1. `VITE_BACKEND_MODE=local`: o front aponta para a API Spring Boot rodando na máquina (ex: `http://localhost:8080`), que usa SQLite (`jdbc:sqlite:dineiro.db`). Nenhum token é anexado.
2. `VITE_BACKEND_MODE=remote`: o front aponta para o servidor (PostgreSQL) e anexa JWT.
3. Em ambos os modos o contrato de API é o mesmo: `ITransactionService` → `RemoteTransactionService` (Axios). Não há lógica de negócio duplicada no front-end.
4. O usuário não perde dados ao fechar a aba: os lançamentos estão no SQLite (persistência do back-end, RNF06).
5. Elimina-se o problema do "dois backends": não existe divergência entre IndexedDB e SQLite — há **um único lugar** onde os dados moram.

**Injeção de Dependência no Front-end (ex-RF09):** o front-end Web usa serviços com interface (`ITransactionService`) e uma **única implementação** (`RemoteTransactionService` com Axios), sem IndexedDB — detalhes e código na seção **8.6**.

**Autenticação (ex-RF08):**

- No modo `remote`, o `RemoteTransactionService` instancia o `axios` com um **interceptor** que anexa um token JWT (armazenado no `localStorage` chave `authToken`) ao header `Authorization: Bearer <token>`.
- No modo `local` (front apontando para a API Spring Boot local), o interceptor **não anexa nenhum header** (ou anexa um token dummy apenas para fins de estrutura, sem validade). O front-end não possui tela de login; em modo `local`, simplesmente não envia token.
- O backend terá um filtro `OncePerRequestFilter` que, se detectar a propriedade `app.security.enabled=false` (no profile `local`), ignora a validação do JWT e libera todas as rotas. No profile `prod`, o filtro exige token válido.

#### 8.6. Arquitetura de Comunicação (Injeção de Dependência)

```typescript
// Interface
interface ITransactionService {
  create(data: TransactionDTO): Promise<Transaction>;
  list(filters: FilterDTO): Promise<Transaction[]>;
}

// Implementação Única (API Spring Boot) — usada em modo local E remoto
class RemoteTransactionService implements ITransactionService {
  constructor(private http: AxiosInstance) {}
  async create(data) { return this.http.post('/api/transactions', data); }
}

// Fábrica (definida pelo .env): VITE_BACKEND_MODE = 'local' | 'remote'
// Em AMBOS os modos o front conversa com a API; a diferença é a URL base
// e o anexo (ou não) do token JWT. NÃO existe implementação IndexedDB.
const apiBaseUrl = import.meta.env.VITE_BACKEND_MODE === 'local'
  ? 'http://localhost:8080'           // Spring Boot + SQLite na máquina
  : import.meta.env.VITE_API_URL;     // servidor (PostgreSQL + JWT)

const transactionService = new RemoteTransactionService(axios.create({ baseURL: apiBaseUrl }));
```

### 9. KPI de Desenvolvimento

| ID | KPI | Métrica/Alvo | Método de Validação |
| --- | --- | --- | --- |
| **KPI 04** | **Agilidade de Desenvolvimento** | Back-end (Spring Boot + Gradle) deve inicializar em modo local (SQLite) em **< 8 segundos**. | Monitoramento manual durante o desenvolvimento (`./gradlew bootRun`). |

### 10. Architecture Decision Records (ADR)

> Formato: **Contexto** → **Decisão** → **Consequências**. Cada ADR registra uma decisão que moldou o domínio ou a implementação; novas decisões devem ser adicionadas aqui em vez de alterar silenciosamente a especificação.

#### ADR-001 — Fonte de verdade única local (SQLite via API)

- **Contexto**: o documento antigo definia dois "backends locais" (SQLite no back-end e IndexedDB no front-end), deixando ambíguo quem era a fonte de verdade no uso single-user local.
- **Decisão**: a fonte de verdade é o banco **SQLite**, acessado via API Spring Boot. O front-end **sempre** conversa com a API, inclusive localmente; IndexedDB/Dexie foi removido da arquitetura.
- **Consequências**: sem divergência entre bancos; persistência garantida no back-end (RNF06); o front não duplica lógica de negócio; o contrato da API é o mesmo em `local` e `remote`.

#### ADR-002 — Taxa de câmbio pertence à moeda; moeda base é persistente

- **Contexto**: a taxa era atributo da conta (`exchange_rate_to_base` na `ACCOUNT`) e a moeda base era configurada no front-end — trocar a base invalidava o significado das taxas e não havia configuração persistente de preferências.
- **Decisão**: criar as entidades `CURRENCY` (com `exchange_rate_to_base` relativa à base atual) e `APP_SETTINGS` (com `base_currency`). Ao trocar a base, todas as taxas são recalculadas (`nova_taxa(m) = taxa(m) ÷ taxa(nova_base)`), bloqueando a troca se a nova base não tiver taxa definida.
- **Consequências**: o nome do campo permanece semanticamente correto após trocas; contas apenas referenciam a moeda; uma única taxa por moeda evita inconsistências.

#### ADR-003 — Três tipos de transação com semântica fechada

- **Contexto**: o documento usava `INCOME`/`EXPENSE` mas também definia transferências internas, sem decidir se transferência era entrada, saída ou um terceiro tipo, nem como tratar moedas diferentes.
- **Decisão**: fechar a semântica em `INCOME`, `EXPENSE` e `TRANSFER` (origem e destino internos e distintos; net zero). Transferências entre moedas são permitidas, com `value` na moeda da origem e conversão via taxas das moedas; sem taxa definida, a operação é recusada (400).
- **Consequências**: validações determinísticas por tipo; o saldo consolidado não é afetado por transferências; regras de recálculo de saldo por conta (Domínio 4.3).

#### ADR-004 — `RECURRING_TEMPLATE` derivado do modelo de transação

- **Contexto**: o template tinha `account_id` único e não possuía `currency` nem origem/destino, divergindo do modelo de transação.
- **Decisão**: o template usa a mesma estrutura de origem/destino da transação (`source_account_id`, `destination_account_id`, `source_custom`, `destination_custom`, `counterparty_id`, `currency`) e as mesmas validações por tipo — o template é um "molde" da transação.
- **Consequências**: instâncias geradas herdam todos os campos; menos lógica duplicada; recorrências de `TRANSFER` são suportadas.

#### ADR-005 — `autoConfirm` por catch-up na inicialização (sem processo contínuo)

- **Contexto**: agendar confirmações com `@Scheduled` exigiria um processo rodando 24/7; com app fechado ou computador desligado, confirmações seriam perdidas.
- **Decisão**: no MVP não há agendamento contínuo — na inicialização, o sistema realiza o catch-up das ocorrências vencidas (`<= hoje`) de templates com `autoConfirm = true`, de forma idempotente; confirmação sob demanda continua disponível por endpoint.
- **Consequências**: nenhuma confirmação pendente se perde (apenas atrasa até a próxima execução); comportamento simples e testável; sem dependência de infraestrutura de agendamento.

#### ADR-006 — `COUNTERPARTY` sem tipo `INTERNAL/EXTERNAL`

- **Contexto**: `COUNTERPARTY` tinha `type = INTERNAL/EXTERNAL`, confundindo-se com `ACCOUNT` (que já representa entidade interna com saldo).
- **Decisão**: Account = **onde o dinheiro está**; Counterparty = **com quem/qual entidade ocorreu a operação** (sempre externa). O campo `type` foi removido; entidades internas são representadas exclusivamente por `ACCOUNT`.
- **Consequências**: modelo conceitual sem ambiguidade; exemplos como "Banco Inter" classificados como Conta; menos estados inválidos possíveis.

#### ADR-007 — `balance` como cache derivado do zero

- **Contexto**: o saldo era descrito como "cache", mas a regra matemática era ambígua (soma global geraria dupla contagem com transferências).
- **Decisão**: `balance(conta) = initial_balance(conta) + Σ (movimentos que impactam a conta)`, com recálculo **do zero** (não incremental) após cada escrita, cobrindo **todas** as contas afetadas (união das versões antiga/nova na edição), na mesma transação de banco (atomicidade).
- **Consequências**: invariante verificável por conta (KPI 03); endpoint de auditoria para correção manual; comportamento previsível para transferências e edições multi-conta.
