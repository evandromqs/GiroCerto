# Plano de correcoes e endurecimento do Giro Certo

## Objetivo

Corrigir os defeitos encontrados na auditoria, adicionar logout seguro, impedir repeticao de cards/voz e tornar a deteccao de ofertas flutuantes confiavel quando outro aplicativo, como Waze ou Maps, estiver em primeiro plano.

O trabalho deve ser entregue em fases pequenas, cada uma com testes e criterio de aceite proprio. Nenhuma fase deve misturar refatoracao visual ampla com mudancas de seguranca ou persistencia.

## Principios de implementacao

- Uma oferta deve ter uma unica identidade canonica, independentemente de ter sido lida por acessibilidade, OCR ou notificacao.
- Efeitos colaterais devem ser idempotentes: exibir, falar, notificar, salvar, aceitar ou recusar no maximo uma vez por oferta.
- Nenhuma automacao deve clicar sem pacote, janela e oferta atuais confirmados.
- Dados locais, backup, trabalhos em segundo plano e credenciais devem ser isolados por usuario.
- Backup remoto deve ser voluntario, criptografado no dispositivo, atomico e protegido contra sobrescrita por estado antigo.
- Permissoes sensiveis devem ser opcionais, explicadas no momento de uso e verificadas novamente antes de cada operacao.
- Toda correcao critica precisa de teste de regressao antes da alteracao de producao.

## Fase 0 - Baseline, diagnostico e protecao do trabalho

1. Criar uma branch de correcao e registrar o comportamento da versao 1.0.31 em aparelhos Android 11, 13, 14 e 15.
2. Montar uma matriz manual com Uber aberto, Uber em segundo plano com Waze aberto, notificacao heads-up, popup flutuante, tela bloqueada e oferta substituida rapidamente.
3. Adicionar diagnostico temporario e privado contendo somente horario monotonic, tipo de evento, packageName, windowId, tipo/camada/limites da janela, pacote do root e resultado de parsing. Nao registrar enderecos, nomes, textos completos ou imagens.
4. Capturar o diagnostico real do popup da Uber para descobrir se ele chega como evento da Uber, notificacao, janela atribuida a System UI, janela sem root ou janela protegida contra captura.
5. Manter os testes atuais como baseline e separar testes que exercitam producao daqueles que apenas repetem constantes.

**Criterio de saida:** o time consegue explicar por qual canal cada variante de oferta chega ao Android e possui uma fixture anonimizada para cada formato.

## Fase 1 - Hotfix de seguranca da automacao

### 1.1 Restringir cliques ao alvo correto

- Alterar `AccessibilityActionExecutor` para aceitar somente roots cujo pacote corresponda exatamente ao `targetPackage`.
- Remover o fallback que percorre todas as janelas/pacotes monitorados.
- Exigir um `ActiveOfferToken` com packageName, windowId, fingerprint e prazo de validade antes de aceitar, recusar ou desconectar.
- Antes do clique, revalidar root, pacote, windowId, texto/acao esperada e fingerprint da oferta atual.
- Em caso de ambiguidade, nao clicar; informar ao usuario que a oferta deve ser aberta manualmente.

### 1.2 Confirmar aceite antes de registrar

- Fazer `requestAcceptOffer()` retornar um resultado estruturado e assincrono: `Clicked`, `NotFound`, `StaleOffer`, `WrongWindow` ou `TimedOut`.
- Registrar a corrida apenas depois de `Clicked` e, preferencialmente, de uma confirmacao observavel de que a oferta saiu ou virou corrida ativa.
- Aplicar uma chave idempotente no registro para impedir insercao duplicada em retentativas.

### 1.3 Tornar a recusa atrasada cancelavel

- Manter um `Job` por pacote.
- Cancelar o job ao receber nova oferta, perder a janela, desativar o copiloto ou destruir o servico.
- Depois dos 800 ms, comparar novamente fingerprint, epoch, packageName e windowId antes de clicar.

### 1.4 Expirar comandos de voz

- Substituir `_lastAnalyzedRide` como fonte de comandos por `ActiveOfferState` com TTL curto.
- Limpar a oferta ao desaparecer a janela, ao chegar outra oferta, ao aceitar/recusar, ao fechar o card e em `onDestroy()`.
- Fazer comandos sem oferta atual responderem "Nenhuma oferta ativa" sem executar acao.

### 1.5 Impedir que o TTS acione o reconhecimento

- Pausar o `SpeechRecognizer` antes de qualquer fala.
- Retomar apenas em `UtteranceProgressListener.onDone()` ou tratar `onError()`; remover temporizador baseado no tamanho do texto.
- Ignorar resultados capturados durante uma utterance ativa e aplicar um pequeno periodo de guarda apos o fim do audio.

### 1.6 Redesenhar o card de atualizacao

- Substituir o `AlertDialog` atual por um componente compacto e responsivo, limitado pela largura disponivel e com rolagem interna apenas quando o texto realmente exceder a altura segura.
- Estruturar o card em quatro blocos curtos: versao, resumo da atualizacao, status/progresso e acao principal.
- Manter uma unica acao primaria por fase: `Baixar`, `Cancelar`, `Instalar` ou `Tentar novamente`; usar uma acao secundaria discreta para `Agora nao`/`Continuar usando`.
- Mostrar changelog resumido com no maximo tres itens e opcao de expandir, evitando textos tecnicos longos no estado inicial.
- Animar a barra determinada com `animateFloatAsState` ou `Animatable`, sem reiniciar a animacao a cada consulta do `DownloadManager`.
- Usar barra indeterminada durante consulta e verificacao do APK; durante download, exibir progresso real, percentual e status curto. Respeitar a configuracao de reducao de animacoes do sistema.
- Preservar estado durante rotacao, retorno do instalador e recriacao do processo, sempre refletindo o download real mantido pelo Android.
- Evitar saltos de tamanho entre `AVAILABLE`, `DOWNLOADING`, `VERIFYING`, `READY` e `FAILED`.
- Garantir contraste nos temas claro/escuro, texto com escala grande, largura estreita e alvos de toque de pelo menos 48dp.
- Manter as garantias existentes: HTTPS, SHA-256, assinatura do APK, arquivo privado e permissao explicita do Android para instalar.

### 1.7 Atualizar e padronizar os icones internos

- Inventariar todos os `R.drawable.ic_*`, usos por `painterResource`, icones do menu inferior, onboarding, ajustes, copiloto, historico, metas, atualizador, compartilhamento e estados vazios.
- Comparar os VectorDrawables em `app/src/main/res/drawable` com as fontes editaveis em `design/icons`; definir estas ultimas como fonte oficial e eliminar divergencias.
- Redesenhar os icones internos como uma familia unica: grade de 24dp, area optica consistente, stroke equivalente, cantos e terminais coerentes e leitura correta em 18dp, 24dp e 32dp.
- Corrigir especificamente os icones de Home, Diario/Ganhos, Metas, Ajustes, Copiloto, Historico, Perfil, Avancado, atualizar, baixar, instalar/abrir, fechar, compartilhar, editar, mapa, distancia, relogio e notificacao.
- Nao substituir logotipos oficiais das plataformas por glifos genericos; manter Uber, 99, iFood e Keeta separados da familia funcional do app.
- Fazer tint por tema no Compose, evitando cores fixas dentro do vetor, exceto marca ou cor semantica intencional.
- Adicionar `contentDescription` quando o icone for a unica informacao da acao; manter `null` quando for decorativo e o controle ja possuir rotulo acessivel.
- Remover recursos nao usados somente depois de confirmar referencias no codigo, XML, manifest e ProGuard/resources shrinker.
- Gerar uma pagina/screenshot de inventario em temas claro e escuro para revisao visual antes de substituir os recursos de producao.

**Testes obrigatorios:** pacote errado, duas janelas simultaneas, oferta substituida durante atraso, botao inexistente, oito tentativas sem sucesso, TTS longo contendo palavras de comando, comando emitido depois do TTL, estados completos do atualizador, rotacao durante download, fontes 1.0x/1.5x/2.0x e screenshots dos icones em tema claro/escuro.

**Criterio visual da 1.0.32:** o card de atualizacao deve caber sem corte em uma tela compacta de 360x640dp, continuar utilizavel com fonte 200%, apresentar uma unica acao primaria e mostrar progresso suave sem divergir do percentual real. Todos os icones internos visiveis devem pertencer a mesma familia visual e permanecer reconheciveis nos dois temas.

## Fase 2 - Pipeline unico de deteccao e antirrepeticao

### 2.1 Criar uma identidade canonica

Introduzir `OfferFingerprint`, calculado apos normalizacao, com:

- plataforma/pacote;
- valor em centavos;
- distancia total e de embarque quantizadas;
- duracao;
- origem/destino normalizados quando existirem;
- avaliacao normalizada quando existir.

OCR e acessibilidade devem tolerar pequenas variacoes de leitura. O campo `source` nunca deve fazer parte da identidade.

### 2.2 Implementar maquina de estados por pacote

Estados recomendados: `Idle`, `Collecting`, `Active`, `Delivered`, `Accepted`, `Rejected` e `Expired`.

- Leituras parciais da mesma janela alimentam `Collecting` sem emitir efeitos.
- A primeira leitura completa cria `Active`.
- Card, voz, notificacao e autosave consomem o mesmo fingerprint e possuem marcadores separados de entrega.
- Releituras atualizam `lastSeen`, mas nao reabrem card nem repetem som.
- Alteracoes pequenas causadas por OCR devem ser reconciliadas com a oferta ativa; alteracao material cria nova oferta.
- Ausencia da janela por um periodo definido, clique, cancelamento ou mudanca de tela leva a `Expired`.

### 2.3 Unificar os gates existentes

- Substituir identidades independentes de `OfferDeliveryGate`, `VoiceAnnouncementGate`, `savedOffers` e `RecentOffers` por um `OfferSessionStore` central.
- Usar `SystemClock.elapsedRealtime()` em todos os TTLs.
- Nunca renovar a janela de deduplicacao de maneira que uma leitura ruidosa consiga gerar uma nova sessao ou manter uma sessao antiga para sempre.
- Ao receber a mesma oferta por notificacao, acessibilidade e OCR, escolher a leitura mais completa e atualizar o card existente.

### 2.4 Evitar repeticao visual e sonora

- `OverlayController.showOverlay()` deve ser idempotente por fingerprint: atualizar o card atual, nao remover e recriar.
- TTS deve usar `QUEUE_FLUSH` somente para uma oferta realmente nova; uma melhoria de dados da mesma oferta nao deve falar novamente.
- Definir cooldown adicional por plataforma apenas como protecao secundaria, nunca como identidade principal.

**Testes obrigatorios:** 100 frames iguais, valores OCR oscilando dentro da tolerancia, mesma oferta pelas tres fontes, card recolhido pelo usuario, oferta nova com mesmo valor, duas plataformas simultaneas e reinicio do servico.

## Fase 3 - Detectar oferta da Uber fora do aplicativo

### 3.1 Corrigir a observacao de janelas

- Tratar `TYPE_WINDOWS_CHANGED` antes de descartar eventos cujo packageName nao esteja na lista, pois a mudanca pode ser publicada pelo System UI enquanto a janela visivel pertence a Uber.
- Enumerar janelas interativas e registrar owner explicito, root package, windowId, camada e limites; nao inferir o pacote pelo texto.
- Manter evidencias de propriedade com TTL curto, sem deixar um root de System UI sobrescrever uma evidencia recente da Uber sem validacao.
- No Android 14+, preferir `takeScreenshotOfWindow(windowId)` para capturar somente a janela identificada.
- No Android 11-13, usar captura da tela e recorte apenas quando os limites e a propriedade da janela estiverem confirmados. Nunca analisar a tela inteira sem atribuicao segura.

### 3.2 Adicionar `NotificationListenerService` como fallback opcional

- Criar um listener declarado com `BIND_NOTIFICATION_LISTENER_SERVICE`, desativado ate consentimento explicito.
- Mostrar uma explicacao separada na tela Copiloto e abrir `ACTION_NOTIFICATION_LISTENER_SETTINGS` somente apos acao do usuario.
- Filtrar imediatamente apenas os pacotes habilitados de motorista; processar somente notificacoes alerting/heads-up e descartar o restante.
- Extrair somente os campos necessarios, localmente, sem armazenar texto bruto da notificacao.
- Enviar o resultado para o mesmo `OfferSessionStore`, evitando duplicacao com acessibilidade/OCR.
- Exibir no diagnostico se a permissao foi negada, revogada, bloqueada por perfil de trabalho ou indisponivel no aparelho.

### 3.3 Limites e fallback seguro

- Se a Uber usar `FLAG_SECURE`, nao expuser arvore acessivel e nao publicar os dados na notificacao, o Android nao oferece um canal legitimo para ler o popup. Nesse caso, mostrar "Oferta detectada, abra a Uber para analisar".
- Nao adotar `MediaProjection` continuo como solucao padrao: ele exige consentimento visivel, aumenta consumo e amplia muito a superficie de privacidade.
- Validar a solucao em aparelhos Samsung, Xiaomi/POCO e Android puro, pois fabricantes tratam overlays e segundo plano de forma diferente.

**Criterio de aceite:** com Waze em primeiro plano, uma oferta heads-up/popup da Uber deve gerar uma unica analise e um unico audio em ate dois segundos, sem ler conteudo do Waze. Se o Android impedir a leitura, o app deve explicar o motivo e oferecer abrir a Uber.

## Fase 4 - Logout e isolamento completo por usuario

### 4.1 Botao de logout

- Adicionar secao "Conta" ao final de Ajustes com e-mail atual e botao "Sair da conta".
- Exibir confirmacao explicando o destino dos dados locais e do backup.
- Durante logout: bloquear novos comandos, parar TTS/reconhecimento, esconder overlay, limpar oferta ativa, cancelar jobs de rejeicao e sincronizacao, fazer logout do Firebase e limpar a sessao local.
- O estado do `AuthManager` deve fazer `AppEntry` voltar automaticamente para Login.

### 4.2 Separar dados por usuario

- Introduzir `UserDataScope(userId)` e usar arquivos/bancos com namespace derivado de hash do userId, nunca o ID bruto no nome.
- Migrar uma unica vez os dados legados somente para o usuario que comprovadamente os possui; se a propriedade for ambigua, pedir escolha explicita.
- Ao trocar usuario, fechar repositorios antigos e abrir o escopo novo antes de renderizar qualquer tela.
- Nunca alterar apenas `profile_owner` mantendo o ledger carregado.

### 4.3 Sessao valida

- Validar `/auth/session` na inicializacao.
- Enquanto valida, usar estado `CheckingSession`; nao mostrar dados protegidos.
- Em 401, executar o mesmo fluxo central de logout.
- Adicionar endpoint de revogacao e armazenar identificador da sessao para invalidar o token no servidor ao sair.

**Testes obrigatorios:** A sai e B entra no mesmo aparelho, logout offline, token expirado, processo recriado durante logout e overlay ativo durante logout.

## Fase 5 - Backup seguro, voluntario e consistente

### 5.1 Consentimento e vinculo com usuario

- Remover `cloudBackup.schedule()` do startup incondicional.
- Criar preferencia `cloudBackupEnabled` por usuario, desativada por padrao, com tela de consentimento e estado da ultima sincronizacao.
- Nomear o trabalho unico com o escopo do usuario e cancela-lo ao sair da conta.
- Vincular cada backup ao userId autenticado no servidor; nao confiar apenas em ID e segredo globais do aparelho.

### 5.2 Criptografia ponta a ponta do payload

- Gerar chave de dados aleatoria no dispositivo e usar AES-256-GCM com nonce unico.
- Autenticar no AAD a versao, backupId, userId e clientRevision.
- Guardar no servidor somente ciphertext, nonce, salt/metadados e hash do segredo; nunca JSON financeiro legivel.
- Proteger a chave local com Android Keystore. O codigo de recuperacao deve permitir derivar/desembrulhar a chave, com formato versionado e checksum.
- Planejar migracao compativel de backups v1 para v2, sem apagar v1 ate confirmar upload e restauracao v2.

### 5.3 Concorrencia e versao

- Trocar timestamp como controle principal por `clientRevision` monotonic ou `baseVersion` retornada pelo servidor.
- Fazer UPSERT somente quando a revisao enviada for mais nova; responder 409 para estado obsoleto.
- Serializar uploads com unique work e mutex por usuario; retentativas devem reutilizar a mesma revisao/payload.

### 5.4 Restauracao atomica

- Baixar e autenticar/decriptar o payload inteiro.
- Validar schema, versao, limites e todas as colecoes antes de qualquer escrita.
- Gravar em armazenamento temporario ou transacao e trocar o estado ativo somente depois de tudo passar.
- Suspender agendamento de backup durante restauracao e emitir um unico sync apos commit.
- Oferecer semanticas distintas: `Substituir tudo` e `Mesclar`, com preview de quantidades.

### 5.5 Exportacao realmente completa

- Criar um agregador versionado que inclua ledger, perfil, corridas, configuracoes e metadados necessarios.
- Excluir tokens, credenciais, segredos, permissoes e caches.
- Ate isso existir, renomear a opcao atual para "Exportar perfil e ganhos".

**Testes obrigatorios:** payload corrompido, segredo errado, backup antigo concorrente, dois aparelhos, restauracao interrompida, v1 para v2, logout com worker pendente e verificacao de que o banco nao contem dados legiveis.

## Fase 6 - Consistencia financeira e de plataformas

- Remover fallback de plataforma desconhecida para Uber.
- Incluir inDrive e todas as plataformas monitoradas no modelo ou usar `UNKNOWN` sem contabilizacao automatica.
- Centralizar `PlatformResolver` compartilhado por parser, overlay, historico e ledger.
- Criar `OfferId` persistente/idempotency key e fazer autosave e aceite atualizarem o mesmo registro.
- Separar os estados `Analyzed`, `Accepted`, `Completed` e `Rejected`; apenas o estado apropriado entra nos ganhos realizados.
- Fazer restauracao `replace` apagar registros locais ausentes no backup.

**Testes obrigatorios:** inDrive, pacote desconhecido, autosave seguido de aceite, retentativa do aceite e fechamento por plataforma.

## Fase 7 - Estado de UI e navegacao

- Transformar `operation.completed` em evento consumivel emitido pelo `ProfileViewModel`, ou retornar resultado pela navegacao.
- Escopar o ViewModel ao fluxo/tela correto; nao reutilizar evento do onboarding na tela Metas.
- Testar rotacao, process death, primeiro acesso a Metas e retorno do Diario.
- Revisar textos que prometem comportamento diferente do codigo, especialmente backup, privacidade e clique em outros aplicativos.

## Fase 8 - CI, backend e processo de release

- Separar `ci.yml` para todo push/PR e `release.yml` acionado por tag assinada ou workflow manual com verificacao de versao inedita.
- No CI Android executar unitarios, lint, build debug/release e testes instrumentados representativos.
- No backend adicionar lockfile reproduzivel, `tsc --noEmit`, lint e testes de rotas, JWT, tamanho de payload, criptografia envelope, concorrencia e 409.
- Testar a migration em banco efemero e executar rollback/forward test.
- Fazer testes chamados E2E chamarem codigo de producao; testes que apenas verificam constantes devem ser renomeados como contract/static tests.
- Impedir release se qualquer P1, teste de seguranca ou teste de migracao falhar.

## Ordem recomendada de entregas

1. **1.0.32 - Hotfix e acabamento essencial:** Fase 1 completa, logout visivel com limpeza segura minima, deduplicacao central basica, card de atualizacao compacto/responsivo, nova familia de icones internos e testes dos fluxos de clique/voz/update/UI.
2. **1.0.33 - Deteccao confiavel:** Fases 2 e 3, depois de validar fixtures reais do popup Uber.
3. **1.1.0 - Dados por conta:** Fase 4 e migracao de armazenamento por usuario.
4. **1.2.0 - Backup v2:** Fase 5 com migracao controlada e backend atualizado antes do APK.
5. **1.2.1 - Consistencia e UI:** Fases 6 e 7.
6. **Continuo:** Fase 8 deve comecar no hotfix e evoluir junto das demais fases.

## Definition of Done geral

- Correcao acompanhada de teste que falhava antes dela.
- Nenhum clique automatizado sem alvo e oferta atuais confirmados.
- Uma oferta real produz exatamente um card, um audio e um registro logico.
- Troca de conta nao revela nem envia dados da conta anterior.
- Logout encerra sessao, jobs e recursos ativos sem apagar dados silenciosamente.
- Backup exige opt-in, e atomico, versionado, nao regride e e ilegivel no servidor.
- Popup fora do app e analisado por um canal autorizado ou recebe fallback claro e seguro.
- CI valida Android, backend e migrations antes de publicar.

## Referencias tecnicas oficiais

- Android `AccessibilityService`, `getWindows()` e `takeScreenshotOfWindow()`.
- Android `AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS`.
- Android `NotificationListenerService` e acesso concedido pelo usuario.
- Android `UtteranceProgressListener.onDone()` para sincronizacao do TTS.
- Android WorkManager Unique Work para impedir trabalhos duplicados.

