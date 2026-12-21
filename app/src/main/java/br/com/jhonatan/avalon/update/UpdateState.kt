package br.com.jhonatan.avalon.update

/** Em que ponto está a atualização do jogo (mostrado no menu inicial). */
sealed interface UpdateState {
    /** Ainda não consultou. */
    data object Idle : UpdateState

    /** Consultando a versão mais recente no GitHub. */
    data object Checking : UpdateState

    /** Já está na versão mais recente. */
    data class UpToDate(val build: Int) : UpdateState

    /** Existe uma versão mais nova. */
    data class Available(val build: Int, val sizeBytes: Long) : UpdateState

    /** Baixando o APK. [percent] vai de 0 a 100 (-1 = tamanho desconhecido). */
    data class Downloading(val build: Int, val percent: Int) : UpdateState

    /** O Android ainda não deixou o Avalon instalar apps: o jogador precisa permitir e voltar. */
    data class NeedsPermission(val build: Int) : UpdateState

    /** O instalador do Android foi aberto. */
    data class Installing(val build: Int) : UpdateState

    /** Algo deu errado (sem internet, repositório privado, etc.). */
    data class Failed(val message: String) : UpdateState
}
