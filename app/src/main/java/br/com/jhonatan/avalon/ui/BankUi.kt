package br.com.jhonatan.avalon.ui

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import br.com.jhonatan.avalon.engine.Balance
import br.com.jhonatan.avalon.model.BatteryId
import br.com.jhonatan.avalon.model.GameState
import br.com.jhonatan.avalon.model.UpgradeCategory
import br.com.jhonatan.avalon.model.UpgradeId
import br.com.jhonatan.avalon.ui.BankIcons.drawBankIcon
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sin

/** Um ícone do banco/upgrades dentro de um Canvas pequeno. Pisca quando [blink] está ligado. */
@Composable
fun BankIconView(
    frame: MutableIntState?,
    icon: BIcon,
    color: Color,
    size: Dp,
    alpha: Float = 1f,
    blink: Boolean = false
) {
    Canvas(modifier = Modifier.size(size)) {
        if (frame != null && frame.intValue < 0) return@Canvas
        var a = alpha
        if (blink) {
            val now = SystemClock.uptimeMillis() / 1000f
            a *= 0.35f + 0.65f * (0.5f + 0.5f * sin(now * 9f))
        }
        drawBankIcon(icon, color, Offset.Zero, this.size.minDimension, alpha = a)
    }
}

private fun stateWord(frac: Float): String = when {
    frac > 0.9f -> "CHEIA"
    frac > 0.55f -> "BOA"
    frac > 0.25f -> "NA METADE"
    else -> "CRÍTICA"
}

private val batteryNotes = mapOf(
    BatteryId.ION to "A pilha clássica de três barrinhas. Recarrega devagar, mas é a base confiável do banco.",
    BatteryId.PLASMA to "Pilha com raio dentro: carrega rápido, mas enquanto carrega esquenta o reator.",
    BatteryId.QUANTICA to "Átomo dentro da pilha. Rara e com carga enorme: guarde pra hora do aperto, recarrega bem devagar.",
    BatteryId.CAPACITOR to "Descarga instantânea pro escudo quando ele está quase caindo. Dispara sozinho abaixo de 18% ou na mão.",
    BatteryId.SOLAR to "Solzinho em cima da pilha: carrega sozinha entre as rotações, enquanto não tem chuva caindo."
)

// ====================================================================== faixa de baterias

/** Faixa embaixo do holograma: trava até a 4ª rotação; depois mostra o banco e as ações. */
@Composable
fun BankStrip(
    frame: MutableIntState,
    state: GameState,
    onShop: () -> Unit,
    onShield: () -> Unit,
    onRepair: () -> Unit,
    onEconomy: () -> Unit,
    onCapacitor: () -> Unit,
    onInjetor: () -> Unit,
    onQuantico: () -> Unit
) {
    if (!state.battUnlocked) {
        val shape = RoundedCornerShape(8.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(Color(0x55010A12))
                .border(1.dp, Pal.Muted.copy(alpha = 0.3f), shape)
                .padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BankIconView(null, BIcon.ION, Pal.Muted, 16.dp, alpha = 0.55f)
            Spacer(modifier = Modifier.width(6.dp))
            Mono(
                "BATERIAS E UPGRADES LIBERAM NA ${Balance.BATT_UNLOCK_ROTATION}ª ROTAÇÃO · " +
                    "ROTAÇÃO ${minOf(state.rotations, Balance.BATT_UNLOCK_ROTATION)} DE ${Balance.BATT_UNLOCK_ROTATION}",
                Pal.Muted, 9, Modifier.weight(1f), spacing = 0.5f, maxLines = 2
            )
            Spacer(modifier = Modifier.width(6.dp))
            Mono("◆ ${state.credits}", Pal.Amber, 11, bold = true, maxLines = 1)
        }
        return
    }

    val frac = state.battFrac
    val col = bankColor(frac)
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        // banco total
        Row(verticalAlignment = Alignment.CenterVertically) {
            Mono("BANCO", Pal.Muted, 9, Modifier.width(40.dp), spacing = 1f, maxLines = 1)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Pal.Cyan.copy(alpha = 0.12f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(fraction = frac.coerceIn(0f, 1f))
                        .background(col)
                )
            }
            Mono(
                "${(frac * 100f).roundToInt()}% ${stateWord(frac)}",
                col, 9, Modifier.width(96.dp), bold = true, align = TextAlign.End, maxLines = 1
            )
        }
        // as 5 baterias + loja de upgrades
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
            for (b in BatteryId.values()) {
                BatteryCell(frame, b, state.battCharge[b.ordinal], Modifier.weight(1f))
            }
            ShopButton(state.credits, state.bankPrompt, onShop)
        }
        // ações de carga
        val enough = state.spendable >= Balance.BATT_SPEND_COST
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            ActionButton(
                frame, "ESCUDO −20", BIcon.SHIELD_DOUBLE, Pal.Cyan, Modifier.weight(1f),
                dim = !enough, hot = state.bankPrompt && enough, onClick = onShield
            )
            ActionButton(
                frame, "REPARO −20", BIcon.WRENCH, Pal.Amber, Modifier.weight(1f),
                dim = !enough, hot = state.bankPrompt && enough, onClick = onRepair
            )
            ActionButton(
                frame, "GUARDAR", BIcon.SOLAR, Pal.Green, Modifier.weight(1f),
                lit = state.economy, onClick = onEconomy
            )
            ActionButton(
                frame, "CAPACITOR", BIcon.CAPACITOR, Pal.Violet, Modifier.weight(1f),
                dim = !state.capacitorReady, onClick = onCapacitor
            )
        }
        val hasInj = (state.upgradeBits and UpgradeId.INJETOR.bit) != 0
        val hasQua = (state.upgradeBits and UpgradeId.NUCLEO_QUANTICO.bit) != 0
        if (hasInj || hasQua) {
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                if (hasInj) {
                    val (txt, lit, dim) = activeLabel("INJETOR", state.injetorActive, state.injetorCooldown)
                    ActionButton(frame, txt, BIcon.INJETOR, Pal.Orange, Modifier.weight(1f), lit = lit, dim = dim, onClick = onInjetor)
                }
                if (hasQua) {
                    val (txt, lit, dim) = activeLabel("NÚCLEO QUÂNTICO", state.quanticoActive, state.quanticoCooldown)
                    ActionButton(frame, txt, BIcon.NUCLEO_QUANTICO, Pal.VioletLight, Modifier.weight(1f), lit = lit, dim = dim, onClick = onQuantico)
                }
            }
        }
    }
}

private fun activeLabel(name: String, active: Float, cooldown: Float): Triple<String, Boolean, Boolean> = when {
    active > 0f -> Triple("$name ${ceil(active).toInt()}s", true, false)
    cooldown > 0f -> Triple("$name ${ceil(cooldown).toInt()}s", false, true)
    else -> Triple(name, false, false)
}

@Composable
private fun BatteryCell(frame: MutableIntState, b: BatteryId, charge: Float, modifier: Modifier) {
    val f = (charge / b.capacidade).coerceIn(0f, 1f)
    val c = bankColor(f)
    val shape = RoundedCornerShape(7.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(Color(0x55010A12))
            .border(1.dp, c.copy(alpha = 0.45f), shape)
            .padding(horizontal = 3.dp, vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        BankIconView(frame, BankIcons.of(b), c, 22.dp, blink = f < 0.25f)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Pal.Cyan.copy(alpha = 0.12f))
        ) {
            Box(modifier = Modifier.fillMaxHeight().fillMaxWidth(fraction = f).background(c))
        }
        Mono("${(f * 100f).roundToInt()}%", c, 9, bold = true, align = TextAlign.Center, spacing = 0f, maxLines = 1)
    }
}

@Composable
private fun ShopButton(credits: Int, hot: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(7.dp)
    Column(
        modifier = Modifier
            .width(58.dp)
            .clip(shape)
            .background(Pal.Amber.copy(alpha = if (hot) 0.26f else 0.14f))
            .border(1.5.dp, Pal.Amber.copy(alpha = 0.9f), shape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        BankIconView(null, BIcon.WRENCH, Pal.Amber, 22.dp)
        Mono("◆ $credits", Pal.Amber, 11, bold = true, align = TextAlign.Center, spacing = 0f, maxLines = 1)
    }
}

@Composable
private fun ActionButton(
    frame: MutableIntState,
    label: String,
    icon: BIcon,
    color: Color,
    modifier: Modifier,
    lit: Boolean = false,
    dim: Boolean = false,
    hot: Boolean = false,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(8.dp)
    val a = if (dim) 0.4f else 1f
    Row(
        modifier = modifier
            .height(32.dp)
            .clip(shape)
            .background(color.copy(alpha = if (lit) 0.3f else if (hot) 0.2f else 0.08f))
            .border(if (hot || lit) 2.dp else 1.dp, color.copy(alpha = 0.9f * a), shape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 3.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        BankIconView(frame, icon, color, 15.dp, alpha = a)
        Spacer(modifier = Modifier.width(3.dp))
        Mono(label, color.copy(alpha = a), 8, bold = true, spacing = 0f, maxLines = 2)
    }
}

// ====================================================================== loja de upgrades

private fun categoryIcon(c: UpgradeCategory): BIcon = when (c) {
    UpgradeCategory.ESCUDO -> BIcon.SHIELD_DOUBLE
    UpgradeCategory.NAVE -> BIcon.DRONES
    UpgradeCategory.REATOR -> BIcon.FUSAO
}

/** Tela cheia: o banco de baterias e os 12 upgrades. Com ela aberta a simulação fica parada. */
@Composable
fun UpgradeShop(
    frame: MutableIntState,
    state: GameState,
    onBuy: (UpgradeId) -> Unit,
    onClose: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xF2010609))
            .pointerInput(Unit) { detectTapGestures { } },
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .safeDrawingPadding()
                .widthIn(max = 520.dp)
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Mono("BANCO E UPGRADES", Pal.Cyan, 15, bold = true, spacing = 2f, maxLines = 1)
                    Mono("A nave está parada enquanto você escolhe.", Pal.Muted, 10, maxLines = 1)
                }
                Mono("◆ ${state.credits}", Pal.Amber, 18, bold = true, maxLines = 1)
                Spacer(modifier = Modifier.width(10.dp))
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .border(1.dp, Pal.Cyan.copy(alpha = 0.6f), CircleShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onClose
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Mono("✕", Pal.Cyan, 16, bold = true, align = TextAlign.Center, maxLines = 1)
                }
            }
            Mono(
                "Créditos de engenharia: +1 por rotação, +1 por conserto, +1 por aglomerado atravessado e " +
                    "+${Balance.VENT_CREDITS} por ventilar o reator quente.",
                Pal.Muted, 10
            )
            Column(
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SectionTitle("BATERIAS", BIcon.ION, Pal.Cyan, null)
                for (b in BatteryId.values()) {
                    BatteryCard(frame, b, state.battCharge[b.ordinal])
                }
                for (cat in UpgradeCategory.values()) {
                    var n = 0
                    for (u in UpgradeId.values()) if (u.categoria == cat && (state.upgradeBits and u.bit) != 0) n++
                    Spacer(modifier = Modifier.height(4.dp))
                    SectionTitle(cat.rotulo.uppercase(), categoryIcon(cat), if (n > 0) Pal.Green else Pal.Cyan, n)
                    for (u in UpgradeId.values()) {
                        if (u.categoria != cat) continue
                        UpgradeCard(
                            u, installed = (state.upgradeBits and u.bit) != 0,
                            affordable = state.credits >= u.custo, onBuy = { onBuy(u) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }
            GameButton("VOLTAR À MISSÃO", Pal.Cyan, Modifier.fillMaxWidth(), filled = true, onClick = onClose)
        }
    }
}

@Composable
private fun SectionTitle(text: String, icon: BIcon, color: Color, installed: Int?) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BankIconView(null, icon, color, 24.dp)
        Mono(text, color, 12, bold = true, spacing = 3f, maxLines = 1)
        if (installed != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                for (i in 0 until 4) {
                    Box(
                        modifier = Modifier
                            .size(width = 12.dp, height = 4.dp)
                            .background(color.copy(alpha = if (i < installed) 1f else 0.18f))
                    )
                }
            }
        }
    }
}

@Composable
private fun CardFrame(color: Color, content: @Composable RowScope.() -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0x66041A2A))
            .border(1.dp, color.copy(alpha = 0.4f), shape)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) { content() }
}

@Composable
private fun BatteryCard(frame: MutableIntState, b: BatteryId, charge: Float) {
    val f = (charge / b.capacidade).coerceIn(0f, 1f)
    val c = bankColor(f)
    CardFrame(c) {
        BankIconView(frame, BankIcons.of(b), c, 36.dp, blink = f < 0.25f)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Mono(b.nome, Pal.Ink, 12, Modifier.weight(1f), bold = true, maxLines = 1)
                Mono("${charge.roundToInt()}/${b.capacidade.roundToInt()} · ${stateWord(f)}", c, 9, bold = true, maxLines = 1)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Pal.Cyan.copy(alpha = 0.12f))
            ) {
                Box(modifier = Modifier.fillMaxHeight().fillMaxWidth(fraction = f).background(c))
            }
            Mono(batteryNotes[b] ?: "", Pal.Muted, 10)
        }
    }
}

@Composable
private fun UpgradeCard(u: UpgradeId, installed: Boolean, affordable: Boolean, onBuy: () -> Unit) {
    val accent = when {
        installed -> Pal.Green
        affordable -> Pal.Cyan
        else -> Pal.Muted
    }
    CardFrame(accent) {
        BankIconView(null, BankIcons.of(u), accent, 36.dp, alpha = if (installed || affordable) 1f else 0.6f)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Mono(u.nome, Pal.Ink, 12, bold = true, maxLines = 1)
            Mono(u.descricao.replaceFirstChar { it.uppercase() } + ".", Pal.Muted, 10)
        }
        val shape = RoundedCornerShape(8.dp)
        Box(
            modifier = Modifier
                .width(78.dp)
                .height(36.dp)
                .clip(shape)
                .background(accent.copy(alpha = if (installed) 0.2f else if (affordable) 0.18f else 0.05f))
                .border(1.5.dp, accent.copy(alpha = if (installed || affordable) 0.95f else 0.35f), shape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = !installed,
                    onClick = onBuy
                ),
            contentAlignment = Alignment.Center
        ) {
            Mono(
                if (installed) "✓ ATIVO" else if (affordable) "INSTALAR ◆ ${u.custo}" else "◆ ${u.custo}",
                accent, 9, bold = true, align = TextAlign.Center, spacing = 0f, maxLines = 2
            )
        }
    }
}
