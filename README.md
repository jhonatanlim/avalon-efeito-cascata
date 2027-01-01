# Avalon — Efeito Cascata

Jogo de gestão de crise para Android, inspirado na nave Avalon do filme *Passageiros*.
Você é o engenheiro de bordo: um holograma da nave gira no centro da tela enquanto chuvas de
meteoros cada vez mais fortes, um aglomerado energético violeta e falhas em cascata tentam
destruí-la. Resfrie o reator, deixe o escudo regenerar e consertar os pontos vermelhos de
manutenção (minigames) pelo maior tempo possível. A IA de bordo fala tudo em português (voz do
Android + registro de eventos).

- Jogo 100% offline. Sem login, sem anúncios, sem backend, sem dependência paga. A internet só é usada
  se você tocar em **BUSCAR ATUALIZAÇÃO** no menu.
- Kotlin + Jetpack Compose. Pacote `br.com.jhonatan.avalon`. minSdk 26 (Android 8.0), compileSdk/targetSdk 36.
- Retrato, tela cheia, tema espacial escuro.

---

## 1. Como jogar

| O que | Como |
|---|---|
| **Holograma** | Gira sozinho. Uma volta completa = uma "rotação" = uma chuva de meteoros (cada uma mais forte: FORÇA 1, 2, 3…). |
| **Borda do holograma** | Verde (escudo cheio) → amarelo → laranja → vermelho (escudo caindo, mais grossa/brilhante quanto pior). Roxa com vermelho pulsando dentro do aglomerado. |
| **Legenda de ícones** | Rotação · tempestade (amarela→laranja→vermelha) · escudo (enche pelo nível, trinca quando baixo, seta caindo/regenerando) · aglomerado · reator · **baterias** (verde cheia, amarelo na metade, vermelho piscando) · **upgrades de escudo, nave e reator** (4 pontinhos cada = quantos já instalados). Continua sem texto. |
| **Baterias e upgrades** | Liberam na **4ª rotação** (veja a seção 1b). |
| **Barras** | Escudo, Energia e Casco. O calor do reator aparece **só na cor do botão RESFRIAR** (verde→amarelo→laranja→vermelho, pulsando no crítico). |
| **RESFRIAR** | Um toque ventila o reator (baixa a temperatura), gasta energia e aumenta a demanda futura do escudo. |
| **Pontos vermelhos** | Tocar abre um minigame (a simulação pausa): sequência de circuitos, sincronia de pulso ou calibração de pressão (reator). Cada um tem tempo limite, contador de erros e "tentar de novo". Falhar piora o sistema; acertar alivia a nave de verdade. O primeiro ponto é a cápsula de hibernação. |
| **Topo** | Silenciar voz (a IA continua ativa e escrevendo no registro) · pausar · reiniciar (toque duas vezes em até 2,5 s). |
| **Fim de jogo** | Casco em 0% ou reator crítico por tempo demais. Tem tela de estatísticas, recorde salvo no aparelho e "Jogar de novo". |

---

## 1b. Baterias e upgrades (a partir da 4ª rotação)

**Banco de 5 baterias** (cada uma com seu ícone): íon (recarrega devagar), célula de plasma (rápida, mas esquenta o reator
enquanto carrega), quântica (carga enorme, recarrega bem devagar), capacitor de emergência (descarrega sozinho no escudo
quando ele cai abaixo de 18%, ou na mão) e solar (só carrega quando não há meteoros caindo).
Cor de cada uma: verde (cheia), amarelo (metade), vermelho piscando (crítica). Com o banco quase vazio o escudo perde reforço:
até +15% de dano e regeneração mais lenta.

**A cada chuva** (a partir da 4ª rotação) o banco é drenado e você escolhe, na faixa abaixo do holograma:

| Botão | O que faz |
|---|---|
| **ESCUDO −20** | gasta 20 de carga: devolve 15% de escudo na hora e acelera a regeneração por 12 s |
| **REPARO −20** | gasta 20 de carga: conserta o pior ponto vermelho sem minigame (ou reforça casco e energia se não houver) |
| **GUARDAR** | modo economia: as baterias recarregam 60% mais rápido até a próxima chuva |
| **CAPACITOR** | descarga manual do capacitor no escudo (ele também dispara sozinho) |
| **INJETOR / NÚCLEO QUÂNTICO** | aparecem depois de comprados; mostram o tempo ativo ou de recarga |

**Créditos de engenharia (◆):** +1 por rotação, +1 por conserto (minigame), +1 por aglomerado atravessado e +3 por ventilar o
reator **quando ele já está quente** (a partir de 50 de calor — assim não dá para fabricar crédito apertando RESFRIAR sem parar).
Toque no botão **◆** (chave inglesa) para abrir a **loja de upgrades**; com a loja aberta a nave fica parada.

| Categoria | Upgrade (custo ◆) | Efeito real |
|---|---|---|
| Escudo | Escudo duplo (2) | cada meteoro tira 25% menos do escudo |
| Escudo | Escudo regenerativo (3) | regeneração 1,8× mais rápida |
| Escudo | Escudo de plasma (4) | meteoro grande causa 45% do dano; quase nada atravessa |
| Escudo | Matriz de escudo (5) | regeneração gasta 40% menos energia; aglomerado atrapalha menos |
| Nave | Casco reforçado (2) | o que atravessa machuca metade; desgaste do casco −25% |
| Nave | Drones de reparo (4) | a cada 20 s conserta o pior ponto vermelho sozinho |
| Nave | Sensores (2) | avisa antes da chuva; a chuva drena 20% menos das baterias |
| Nave | Propulsor iônico (3) | 1 em cada 4 meteoros é desviado sem dano |
| Reator | Núcleo de fusão (3) | +8 de energia na hora, regeneração de energia +25%, baterias +30% |
| Reator | Dissipador (2) | reator esquenta 25% menos, resfria mais rápido, RESFRIAR rende mais |
| Reator | Injetor (3) | ativo: 18 s com energia e recarga das baterias em dobro (esquenta o reator); recarga de 58 s |
| Reator | Núcleo quântico (5) | ativo: 16 s de energia infinita, escudo +4%/s e banco intacto; recarga de 91 s |

Os números ficam em `Balance.kt` (seção "Baterias", "Créditos" e "Upgrades") e em `model/Models.kt` (custos e textos).

---

## 1c. Som, tato e efeitos de tela (imersão)

Tudo é gerado por código (nada de arquivos de áudio ou imagem) e o jogo continua 100% offline.

**Som** (`audio/SynthCore.kt` gera as ondas; `audio/AmbientAudio.kt` toca com `AudioTrack`):

| Camada | Quando |
|---|---|
| Zumbido do reator | sempre; **sobe de tom com o calor** (48 → 80 Hz), fica instável perto do crítico e **cai de tom** quando a energia acaba |
| Trilha adaptativa | quase silêncio no começo; entram, conforme a **tensão** (força da chuva, escudo, calor, casco): pad → pulso grave → arpejo → sirene dissonante |
| Chuva de meteoros | chiado grave enquanto a chuva cai; **estrondo** em cada impacto (grande × pequeno) |
| Aglomerado violeta | drone estranho que oscila |
| Alarmes | "bip-bop" com escudo ≤ 10% ou casco < 25%; sirene com o reator crítico |
| Batimento | "tum-tum" com o escudo em estado crítico (acompanha a vibração) |

O som ambiente só toca durante a partida; ao pausar, sair do app ou abrir o menu ele para. O botão de silenciar (alto-falante)
agora cala **todos os sons** do jogo e a voz da IA; a vibração continua (é tato).

**Tato** (vibração): cada impacto vibra proporcional ao tamanho do meteoro; **batimento** (tum-tum, mais rápido quanto menor o
escudo) abaixo de 10%; **trepidação** do reator crítico.

**Tela:** tremor do palco em cada impacto (e leve trepidação com o reator crítico); **alerta vermelho** pulsando nas bordas
(escudo ≤ 10%, reator crítico ou casco < 25%); **vidro trincado** a partir de 40% de casco (mais rachaduras quanto pior,
e elas somem se você consertar); **blecaute** com a tela escurecendo e interferência quando a energia chega perto de zero.
Os pulsos são lentos (cerca de 1,2 por segundo) e nunca vão de apagado a cheio de uma vez.

---

## 1d. Voz do escudo: "subindo" × "caindo"

A IA agora diz a direção certa. Caindo: "Escudo em noventa / cinquenta / dez por cento, **caindo**". Voltando a subir:
"Escudo em noventa / cinquenta / dez por cento, **subindo**", e "Escudo em cem por cento" ao encher. As falas obrigatórias
(100 e as de queda) continuam com o texto exato. Para nunca falar algo velho: as falas do escudo valem só ~3,5 s na fila,
uma nova substitui a anterior, a fala é descartada se o escudo já mudou muito, e elas interrompem outras falas comuns.

## 1e. Mais vida no visual

- **Estrelas em 3 camadas** com paralaxe: derivam devagar, balançam com a rotação da nave e acompanham o giro da câmera.
- **Radar** no canto de baixo à esquerda: mostra os meteoros chegando (sem o upgrade **Sensores** só enxerga os que já estão
  perto; com ele mostra a chuva toda e um arco que enche até a próxima chuva e pulsa em âmbar quando ela está chegando).
- **Interferência** no holograma: linhas de varredura finas e uma faixa de luz que desce; fendas de imagem quando a nave
  sofre (tremor forte, escudo ou casco muito baixos).
- **Câmera com o dedo**: arraste para **girar** o holograma, use a **pinça** para ampliar (0,8× a 2,5×; ampliado, arrastar
  move a imagem), **toque duas vezes** (ou no botão "↺ VISTA") para voltar ao normal. Os pontos vermelhos continuam tocáveis
  em qualquer zoom.
- **Toque num sistema** (não vermelho) e aparece um cartão por ~4,5 s com o nome, se está **operacional** ou em **falha**
  (e a gravidade) e uma leitura: escudo %, energia %, o reator em palavras (FRIO, MORNO, QUENTE, MUITO QUENTE, CRÍTICO — a
  temperatura numérica continua escondida de propósito), cápsulas restauradas etc.

## 1f. História, humor da IA e eventos aleatórios

- **Humor da IA**: CALMA, TENSA ou ALIVIADA, conforme a tensão da partida (e boas notícias recentes). Muda o texto de várias
  falas e o jeito de falar: mais rápida e aguda quando tensa, mais lenta quando aliviada. As falas obrigatórias do escudo não mudam.
- **Registros de bordo** (9, em ordem) e **mensagens gravadas de passageiros** (12, sorteadas sem repetir) aparecem em
  momentos **calmos** (sem chuva, escudo > 40%, reator frio, fora do aglomerado), a cada ~40 a 65 s. Aparecem em violeta no
  registro e a IA fala. Se não houver um momento calmo em ~25 s, aquele registro é pulado.
- **Eventos aleatórios** (a partir da 3ª rotação, só em momento calmo, intervalo de 45 a 80 s, nunca dois ao mesmo tempo):
  - **Erupção solar** (16 s): o reator esquenta mais, o escudo regenera 10% mais devagar e a bateria solar carrega 3×.
  - **Sinal de nave à deriva** (12 s para responder): botão **SINAL**. 65% de chance de ser real (+2 créditos de engenharia e
    +10 de carga nas baterias); 35% é eco falso (−12 de energia e +10 no calor do reator). Se ignorar, o sinal se perde.
  - **Falha de sensores** (9 s): as **barras** de escudo, energia e casco mentem (variam com ruído) e a tela tem fendas de
    imagem. O motor e o holograma continuam verdadeiros, e a IA avisa na hora.

---

## 1g. Voz da IA: Gemini TTS (voz da nuvem) com a voz do sistema de reserva

A IA de bordo pode falar com a voz do **Gemini TTS** (Google), bem mais natural que o `TextToSpeech` do Android. A voz
padrão é **Aoede** (também há Sulafat, Vindemiatrix e Achernar). Tudo é feito pelo menu **VOZ DA IA** (também na pausa).

**Como ligar**
1. Pegue uma chave grátis no Google AI Studio (`aistudio.google.com` → *Get API key*).
2. No jogo: **VOZ DA IA → cole a chave → SALVAR → TESTAR VOZ**. Se o teste falhar, a tela mostra o erro real devolvido pelo Google.
3. (Recomendado) **ESSENCIAIS** (71 falas: escudo, alertas, eventos e chuvas) ou **TODAS** (316). Um toque só: elas ficam no
   celular e tocam na hora, sem internet e sem gastar o limite de uso do Google. Veja "Download automático" abaixo.

**Download automático das falas.** O plano grátis do Google aceita poucos pedidos por minuto (3). O app pede **uma fala a cada
21 s** (20 s + 1 s de folga) e não precisa de novos toques:
- se o Google responde "devagar" (429), ele **espera e repete a mesma fala**; se a internet cai, espera e tenta de novo; só para de
  vez se a chave for recusada, se o limite **do dia** acabar ou se o erro persistir (o que já baixou fica guardado);
- continua com a tela apagada ou com o app em segundo plano (serviço em primeiro plano com notificação de progresso e botão
  PARAR; no Android 13+ o app pede licença para a notificação, mas o download roda mesmo se você negar);
- a meta (essenciais/todas) fica guardada: se o app fechar no meio, **retoma sozinho** na próxima vez que for aberto
  (depois de um limite do dia, só após 3 h);
- **cede a vez enquanto você joga**: as falas pedidas ao vivo dividem a mesma fila de vagas por minuto, então durante a partida
  o download fica em pausa ("Pausado enquanto você joga") e volta quando você pausa ou sai;
- **RITMO**: 3 / 10 / 30 pedidos por minuto. Deixe em 3 no plano grátis; só suba se a sua chave tem plano pago.
Tempo estimado no grátis: ~22 min para as essenciais e ~1 h 45 min para todas (a tela mostra quanto falta).

**A chave NUNCA vai para o código, para este repositório (que é público) nem para o APK.** Ela é digitada no app e fica só nas
preferências privadas do aparelho (`avalon_voice`, fora do backup do Android). Vai apenas no cabeçalho HTTPS `x-goog-api-key`
(nunca na URL) e não é escrita em log. Para apagá-la: **REMOVER CHAVE**.

**Como a fala escolhe a voz**
- Mesma fila por prioridade de antes (CRITICAL passa na frente e corta a fala comum; fala velha é descartada).
- Fala já baixada → toca na hora. Fala nova → só é pedida ao Gemini se houver vaga no ritmo por minuto; o tempo máximo de espera
  é curto (900 ms em alerta crítico, 2,2 s em prioridade alta e 3,2 s em fala comum). Sem vaga ou passou do tempo, **aquela fala
  sai na voz do sistema**.
- Sem internet, sem chave, chave recusada, limite de uso estourado ou erro do servidor: a IA usa a voz do sistema e **descansa**
  da nuvem por um tempo (10 min se a chave foi recusada; cresce até 10 min no limite de uso; 15 a 60 s sem rede) para não
  insistir. Voltou a funcionar, volta sozinha para a voz do Gemini.
- **Humor**: o estilo pedido ao Gemini muda com CALMA / TENSA / ALIVIADA (e um estilo "urgente" nos alertas críticos), e o
  tocador ainda ajusta velocidade e tom um pouco (TENSA mais rápida e aguda, ALIVIADA mais lenta). Se só existir baixada a
  versão calma da fala, ela é reaproveitada e o humor vai só na velocidade e no tom.
- As 4 falas obrigatórias do escudo continuam **exatamente** iguais ("Escudo em cem por cento", "Escudo em noventa / cinquenta /
  dez por cento, caindo"; e "subindo" na volta).
- As falas foram reescritas de forma **menos formal** ("tá", "pra", "a gente", "Segura firme"), em português do Brasil.

**Técnico**: `ai/GeminiTts.kt` (cliente HTTP, Kotlin puro), `ai/MiniJson.kt`, `ai/VoiceCache.kt` (cache em disco, até 120 MB,
os mais antigos saem primeiro), `ai/RateGate.kt` (fila de vagas por minuto do app inteiro), `ai/PackRunner.kt` (o laço do download,
Kotlin puro), `ai/PackDownloader.kt` + `ai/PackService.kt` (thread e serviço em primeiro plano), `ai/CloudVoice.kt`,
`ai/PcmPlayer.kt` (AudioTrack estático; se o aparelho recusar, MediaPlayer com um WAV temporário via `ai/Wav.kt`; se os dois
falharem, o motivo aparece no TESTAR VOZ), `data/VoiceSettings.kt`, `ui/VoiceScreen.kt`.
Modelo: `gemini-3.8-flash-tts` pela API *Interactions*; se o servidor responder que não conhece, tenta o formato antigo
(`generateContent`, `gemini-2.5-flash-preview-tts`) e lembra qual funcionou. O Google Cloud TTS (Neural2-A) **não** foi implementado
(exige ligar outra API no projeto da chave).

---

## 2. Requisitos

- **Android Studio** Narwhal 3 Feature Drop (2025.1.3) ou mais novo. (Ele já traz o JDK 17.)
- Internet na primeira compilação (o Gradle baixa o Android SDK 36 e as bibliotecas).
- Um celular com Android 8.0+ (para instalar o APK).

Sem Android Studio? Use o **Caminho C** (GitHub Actions) abaixo.

---

## 3. Gerar o APK

### Caminho A — Android Studio (mais fácil)

1. Descompacte o `.zip` numa pasta qualquer (ex.: `C:\Projetos\AvalonCascata`).
2. Abra o Android Studio → **File ▸ Open** → escolha a pasta `AvalonCascata` (a que tem o `settings.gradle.kts`).
3. Espere o **Gradle Sync** terminar (barra de progresso embaixo). Se ele pedir para instalar o
   *Android SDK Platform 36* ou aceitar licenças, clique em **Install / Accept**.
4. Menu **Build ▸ Build Bundle(s) / APK(s) ▸ Build APK(s)**.
5. Quando aparecer "APK(s) generated successfully", clique em **locate**. O arquivo é:

   ```
   app/build/outputs/apk/debug/app-debug.apk
   ```

Para rodar direto no celular, sem copiar arquivo: ative a depuração USB (seção 5), conecte o cabo,
escolha o aparelho na barra superior e clique em **Run ▶**.

### Caminho B — linha de comando (Gradle)

Precisa de **JDK 17** (`java -version`) e do Android SDK. Aponte para o SDK de um destes jeitos:

```bash
export ANDROID_HOME=$HOME/Android/Sdk          # Linux/macOS
# ou crie o arquivo local.properties na raiz com:   sdk.dir=/caminho/para/Sdk
```

Aceite as licenças uma vez (`sdkmanager --licenses`) e compile:

```bash
./gradlew assembleDebug            # Windows: gradlew.bat assembleDebug
```

APK em `app/build/outputs/apk/debug/app-debug.apk`.

### Caminho C — GitHub Actions (nada instalado no seu computador)

1. Crie um repositório (pode ser **privado**) no GitHub e envie todo o conteúdo desta pasta
   (inclusive `.github/`).
2. No GitHub: aba **Actions ▸ Compilar APK ▸ Run workflow**. (Também roda sozinho a cada `push` em `main`.)
3. Quando terminar (uns 3–6 min), o APK fica na aba **Releases** do repositório
   (`Avalon-Efeito-Cascata.apk`). Também sai como artefato **avalon-debug-apk** na própria execução.
   O log do build fica na branch `build-logs` (`build.log`).

---

## 4. APK de release assinado

O APK de debug já instala e joga normalmente. O de release é menor (código reduzido) e assinado
com a **sua** chave. Faça uma vez:

1. Crie a chave (guarde o arquivo `.jks` e as senhas num lugar seguro — se perder, não consegue
   mais atualizar o app instalado):

   ```bash
   keytool -genkeypair -v -keystore avalon-release.jks -alias avalon \
           -keyalg RSA -keysize 2048 -validity 10000
   ```

   (No Android Studio: **Build ▸ Generate Signed App Bundle / APK ▸ APK ▸ Create new…** faz o mesmo.)

2. Coloque o `avalon-release.jks` na raiz do projeto, copie `keystore.properties.example` para
   `keystore.properties` e preencha as senhas:

   ```properties
   storeFile=avalon-release.jks
   storePassword=SUA_SENHA
   keyAlias=avalon
   keyPassword=SUA_SENHA
   ```

3. Gere:

   ```bash
   ./gradlew assembleRelease
   ```

   APK assinado em `app/build/outputs/apk/release/app-release.apk`.

Sem o `keystore.properties`, o release sai assinado com a chave fixa do projeto (`app/avalon-debug.keystore`) (instala igual, mas não
serve para publicar na Play Store). O `.gitignore` já impede que a chave e as senhas vão para o Git.

---

## 5. Instalar no celular

**Com cabo (adb)**
1. No celular: **Configurações ▸ Sobre o telefone** → toque 7 vezes em *Número da versão* →
   volte e abra **Opções do desenvolvedor ▸ Depuração USB** (ligue).
2. Conecte o cabo, aceite a autorização no celular e rode:
   ```bash
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```

**Sem cabo**
1. Passe o `.apk` para o celular (Google Drive, e-mail, Telegram, cabo USB como arquivos…).
2. Abra o arquivo no celular. Se pedir, permita **"Instalar apps desconhecidos"** para o app que
   você usou para abrir (Arquivos, Chrome, Drive…).
3. Se o Play Protect avisar "app não verificado", toque em **Instalar mesmo assim** (é um app
   que você mesmo compilou).

**Voz da IA em português:** o jogo usa a voz do Android. Se não houver voz pt-BR, vá em
**Configurações ▸ Sistema ▸ Idiomas ▸ Saída de texto para voz** e instale os dados de voz
*Português (Brasil)* do Google. Sem voz o jogo funciona normalmente: a IA continua escrevendo no
registro de eventos.

---

## 5b. Atualizar o jogo (botão no menu)

No menu inicial há a versão instalada (ex.: `1.0.3 · build 3`) e o botão **BUSCAR ATUALIZAÇÃO**:

1. Toque nele: o jogo consulta a Release mais recente do repositório no GitHub.
2. Se houver uma build maior que a instalada, aparece **BAIXAR E INSTALAR**. Toque, espere o download.
3. O Android abre o instalador. Na primeira vez ele pede para **permitir que o Avalon instale apps**:
   ative, volte ao jogo e toque em **INSTALAR**. Confirme a instalação e pronto (a partida salva e o
   recorde continuam).

Como funciona por baixo:
- Cada compilação do GitHub Actions vira uma Release `build-N`, e o `N` é o `versionCode` do app
  (`-PbuildNumber` no workflow). "N maior que o instalado" = tem versão nova.
- **O repositório precisa ser público** para o celular poder consultar as Releases sem login.
  Em repositório privado o botão mostra "Nenhuma versão publicada foi encontrada…".
- Para uma versão nova sempre poder ser instalada **por cima** da anterior, todas as compilações são
  assinadas com a mesma chave fixa: `app/avalon-debug.keystore` (uso pessoal, fora da Play Store).
  Se você instalou uma build **antiga**, de antes dessa chave, desinstale-a uma única vez antes de
  instalar a nova (o Android recusa trocar a assinatura).
- O APK baixado é validado pelo próprio Android: só instala se for assinado com a mesma chave.

---

## 6. Ajustar a dificuldade

Tudo fica em `app/src/main/java/br/com/jhonatan/avalon/engine/Balance.kt`, com comentários:

| Constante | Efeito |
|---|---|
| `ROTATION_SECONDS` | Duração de uma rotação (= intervalo entre chuvas). |
| `METEORS_BASE`, `METEORS_PER_LEVEL`, `SHOWER_DAMAGE_*` | Quantidade e dano das chuvas, por nível de força. |
| `DEMAND_BASE`, `DEMAND_STEP`, `DEMAND_CAP`, `DEMAND_TO_DRAIN` | Custo crescente de regenerar o escudo. |
| `VENT_*` | Quanto o RESFRIAR esfria, custa e a recarga. |
| `HEAT_*`, `HEAT_CRIT_LIMIT` | Aquecimento do reator e tolerância no crítico. |
| `CLUSTER_*` | Frequência e força do aglomerado violeta. |
| `FIRST_POINT_AT`, `MAX_FAILURES` | Quando surge o 1º ponto vermelho e o limite de falhas simultâneas. |
| `SHOW_TEMPERATURE_BAR` | `true` mostra também uma barra de temperatura em °C (por padrão fica `false`, para o calor aparecer só na cor do botão, como pede o enunciado). |

Em simulações sem interface (jogador "automático"), sem fazer nada a nave cai em ~1m25s; um jogador
médio dura ~3,5–4 min (FORÇA 7–9); um jogador muito bom chega a ~4,5–6,5 min (FORÇA 10–15).
Com os 12 upgrades instalados o mesmo jogador médio dura ~2× mais (a dificuldade continua subindo a cada rotação,
então a partida sempre acaba: o calor do reator cresce a cada nível de chuva).

---

## 7. Estrutura do projeto

```
AvalonCascata/
├── settings.gradle.kts · build.gradle.kts · gradle.properties · gradlew(.bat) · gradle/wrapper/
├── keystore.properties.example      (modelo da assinatura do release)
├── .github/workflows/build-apk.yml  (compila o APK na nuvem)
└── app/
    ├── build.gradle.kts · proguard-rules.pro
    └── src/main/
        ├── AndroidManifest.xml
        ├── res/ (strings, cores, tema, ícone adaptativo)
        └── java/br/com/jhonatan/avalon/
            ├── MainActivity.kt          Activity única, tela cheia, pausa ao sair do app
            ├── GameViewModel.kt         loop do jogo (Choreographer), estado, comandos
            ├── model/                   Models.kt (estados, eventos, sistemas), Format.kt
            ├── engine/                  Balance.kt, GameWorld.kt (simulação), RepairSession.kt (minigames)
            ├── ai/                      Narrator.kt (falas, humor, história), BoardAI.kt (fila de prioridade, voz da nuvem + voz do sistema),
            │                            GeminiTts.kt · MiniJson.kt · VoiceCache.kt · RateGate.kt · PackRunner.kt · Wav.kt (Kotlin puro),
            │                            CloudVoice.kt, PcmPlayer.kt, PackDownloader.kt, PackService.kt (download das falas em 2º plano)
            ├── audio/                   GameAudio.kt (bips e vibração), SynthCore.kt (sintetizador procedural,
            │                            Kotlin puro), AmbientAudio.kt (toca o sintetizador com AudioTrack)
            ├── data/                    GameStore.kt (recorde e partida salva), VoiceSettings.kt (chave e voz, só no aparelho)
            └── ui/                      AvalonApp, GameScreen, HologramRenderer, HoloCamera (giro/zoom), Radar, Legend, Icons,
                                         BankIcons (19 ícones vetoriais das baterias/upgrades),
                                         BankUi (faixa de baterias e loja de upgrades),
                                         ScreenFx (alerta vermelho, vidro trincado, blecaute, interferência, erupção),
                                         RepairOverlay (3 minigames), Screens (início/pausa/fim), VoiceScreen (voz da IA), Widgets, Palette
```

O motor (`model/` + `engine/`) é Kotlin puro, sem dependência do Android.

---

## 8. Decisões de projeto

- **Jetpack Compose** (em vez de uma Activity só com Canvas): barras, botões, telas e minigames ficam
  simples e responsivos em Compose; o holograma é um `Canvas` dentro dele, desenhado à mão em
  2,5D (projeção de linhas, sem biblioteca 3D), com objetos reutilizados para poupar memória.
- **Loop de jogo:** `Choreographer` dentro de uma corrotina do `viewModelScope`, passos de no
  máximo 0,05 s. A interface recebe um estado imutável (`StateFlow`) ~15 vezes por segundo; o
  holograma se redesenha a cada quadro.
- **Pausa e retorno:** ao sair do app o jogo pausa sozinho e grava a partida; ao voltar, o menu
  oferece **CONTINUAR MISSÃO**. A rotação de tela não reinicia nada (o estado vive no ViewModel).
- **Fala da IA:** uma fala por vez, fila por prioridade; alerta crítico corta a fala comum. Os
  marcos do escudo (100/90/50/10%) falam uma vez por queda e rearmam na recuperação.
- **Vitória:** não existe "zerar" (a dificuldade sobe sem parar). A "vitória" é anunciada pelos
  marcos de sobrevivência (a cada 3 min) e pelo aviso de **novo recorde**.
- **targetSdk 36 (Android 16)**: o Android 17 (API 37) já é estável, mas exige o Android Gradle
  Plugin 9.x, que não consegui validar no ambiente em que montei o projeto. Para subir:
  **Tools ▸ AGP Upgrade Assistant** no Android Studio e depois `compileSdk`/`targetSdk` = 37 em
  `app/build.gradle.kts`. O jogo não usa nenhuma API que mude entre 36 e 37.
- **Tablets/dobráveis:** no Android 16+, apps com targetSdk 36 podem ignorar o travamento em retrato
  em telas grandes. O estado é preservado, mas o layout foi pensado para celular em retrato.

---

## 9. Se algo der errado

| Sintoma | Solução |
|---|---|
| `SDK location not found` | Crie `local.properties` com `sdk.dir=...` ou defina `ANDROID_HOME` (Android Studio faz isso sozinho). |
| `Unsupported class file major version` / erro de JDK | Use JDK 17 (Android Studio: **Settings ▸ Build ▸ Gradle ▸ Gradle JDK = jbr-17**). |
| `Failed to find Platform SDK with path: platforms;android-36` | **Tools ▸ SDK Manager** → instale *Android 16 (API 36)*. |
| Sync falha por rede/proxy | Tente de novo com internet liberada para `google()` e `mavenCentral()`. |
| `./gradlew: Permission denied` | `chmod +x gradlew`. |
| App instala mas não fala | Veja "Voz da IA em português" na seção 5. O registro de eventos continua funcionando. |
| Quer recomeçar do zero | Menu ▸ **NOVA MISSÃO** (apaga a partida salva; o recorde permanece). |

---

## 10. O que foi e não foi verificado

Este projeto foi escrito num ambiente **sem acesso ao Google Maven/Android SDK**, então o Gradle
**não foi executado** aqui. O que foi checado:

- motor, modelos e narrador compilados com o `kotlinc` e **simulados** (equilíbrio, salvar/restaurar
  — inclusive o banco, os créditos e os upgrades —, minigames com "bots", falas obrigatórias do escudo
  com o texto exato, liberação das baterias exatamente na 4ª rotação e um teste de cada upgrade sozinho
  contra nenhum upgrade);
- o sintetizador de som foi **renderizado offline** e medido: sem valores inválidos nem cortes, zumbido em 48 Hz
  (frio) e 80 Hz (quente), queda de tom sem energia, impacto e alarme com energia no tom certo, silenciar sem estalo,
  trilha mais forte com mais tensão, ~100× mais rápido que o tempo real. **Como soa de verdade no alto-falante do
  celular só dá para saber ouvindo**;
- o app inteiro passou na checagem de tipos do Kotlin contra o `android.jar` real da API 36
  (TextToSpeech, ToneGenerator, Vibrator, Choreographer, SharedPreferences…) e contra versões
  simplificadas (stubs) das APIs do Compose/AndroidX;
- as falas de "subindo" × "caindo" do escudo foram simuladas (queda até 10% e volta até 100%, oscilação em volta de 50%
  sem repetir fala);
- a história e os eventos aleatórios foram simulados em 24 partidas: só aparecem em momento calmo, nunca dois eventos juntos,
  nunca antes da 3ª rotação, mensagens sem repetir, sinal real em 65% dos casos, +2 créditos no sinal real, e o save antigo
  (sem as chaves novas) continua carregando; o equilíbrio de sobrevivência ficou igual ao de antes;
- a matemática da câmera (giro, zoom em volta dos dedos, limites, deslocamento, reset) foi testada à parte;
- a voz Gemini foi testada **contra um servidor falso** na própria máquina: corpo dos pedidos, chave só no cabeçalho, leitura do
  áudio (WAV, PCM cru, estéreo, curto, ausente), normalização de volume, cache em disco, e cada erro (chave recusada, limite de uso
  com tempo de espera, 404 → formato antigo, 5xx, resposta sem áudio, lentidão, sem rede). As 316 falas fixas foram geradas a partir
  do próprio narrador e conferidas (sem duplicatas, frases do escudo exatas);
- o download das falas foi simulado com relógio falso (uma fala a cada 21 s, nunca mais de 3 pedidos em qualquer minuto; 429 →
  espera 30 s ou o que o Google mandar e repete a mesma fala; internet caindo e voltando; limite do dia; chave recusada; cede a vez
  enquanto joga; cancelar; fala que nunca dá certo é pulada) e a leitura do 429 "por minuto" × "por dia" foi testada contra um
  servidor falso. O serviço em primeiro plano e a notificação **só compilam aqui** (checagem de tipos): como se comportam no
  seu Android só dá para saber rodando;
- XMLs (manifesto, ícone, tema) validados.

**A chamada real ao Gemini NÃO foi testada** (o ambiente não tem a sua chave nem acesso à API): o formato do pedido/resposta
segue a documentação do Google, mas a documentação de referência da API nova não pôde ser lida por completo. Por isso o botão
**TESTAR VOZ** mostra o erro exato do Google. Também são desconhecidos o limite de uso grátis do TTS e como a Aoede soa em
português na prática (o Google a descreve como "leve"; Sulafat é "calorosa" e pode agradar mais).

O que **não** pôde ser provado sem o Gradle: resolução das dependências, empacotamento do APK e o
visual real nas telas (radar, interferência, estrelas, gestos de toque e a voz com humor só dá para julgar rodando no celular). Se o primeiro build acusar algum erro, é pontual — me mande a mensagem.
