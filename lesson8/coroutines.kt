package lesson8

import de.fabmax.kool.KoolApplication
import de.fabmax.kool.addScene
import  de.fabmax.kool.math.Vec3f
import de.fabmax.kool.math.deg
import  de.fabmax.kool.scene.*
import  de.fabmax.kool.modules.ksl.KslPbrShader
import  de.fabmax.kool.util.Color
import  de.fabmax.kool.util.Time
import  de.fabmax.kool.pipeline.ClearColorLoad
import  de.fabmax.kool.modules.ui2.*
import  de.fabmax.kool.modules.ui2.UiModifier.*
import de.fabmax.kool.modules.ui2.setupUiScene


import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import lesson7Alternative.SaveSystem
import lesson7Alternative.ServerWorld
import lesson7Alternative.UiState

// корутина - легковесная задача которая может выполняться параллельно основному потоку задач
// launch - запуска корутины
// delay (ms) - команда приостановки корутины без заморозки основного потока
// Job + cancel() - контроллер управления корутиной, а cancel() останавливает поток корутины и завершает ио

// Использование scene.coroutineScope
// У Kool есть своя область запуска корутин, она удобна тем, что запускает корутины не глобально
// А только внутри сцены, значит когда сцена завершится то корутины внутри данного scope тоже завершаются

class GameState{
    val playerId = mutableStateOf("Oleg")
    val hp = mutableStateOf(100)
    val maxHp = 100

    val poisonTicksLeft = mutableStateOf(0)
    val regenTicksLeft = mutableStateOf(0)
    val stunTickLeft = mutableStateOf(0)

    val attackCooldownMsLeft = mutableStateOf(0L)
    val logLines = mutableStateOf<List<String>>(emptyList())
}

fun pushLog(game: GameState, text: String){
    game.logLines.value = (game.logLines.value + text).takeLast(20)
}

class EffectManager(
    private val game: GameState,
    private val scope: kotlinx.coroutines.CoroutineScope
){
    private var poisonJob: Job? = null
    private var regenJob: Job? = null
    private var stunJob: Job? = null

    fun applyPoison(ticks: Int, damagePerTicks: Int, intervalMs: Long){
        poisonJob?.cancel()
        // если корутина нанесения яда по игроку уже работает(существует)
        // то мы ее отменяем, и нажимаем яд по новой (в будущем здесь вместо отмены будет накладываться поверх старой корутины)
        // cancel - остановка потока, здесь "?" значит безопасный вызов, если poisonJob == null cancel не вызовется

        game.poisonTicksLeft.value += ticks
        pushLog(game, "Яд примененён на ${game.playerId.value} продолжительность $ticks тиков, (урон за тик $damagePerTicks)")

        poisonJob = scope.launch {
            while (isActive && game.poisonTicksLeft.value > 0){
                delay(intervalMs)

                game.poisonTicksLeft.value -= 1

                game.hp.value = (game.hp.value - damagePerTicks).coerceAtLeast(0)

                pushLog(game, "Тик яда - $damagePerTicks урона. HP осталось:  ${game.hp.value}")
            }
            pushLog(game, "poison end")
        }
    }
    fun applyRegen(ticks: Int, healPerTick: Int, intervalMs: Long){
        regenJob?.cancel()
        game.regenTicksLeft.value += ticks
        regenJob = scope.launch {
            while (isActive && game.regenTicksLeft.value > 0){
                delay(intervalMs)
                game.regenTicksLeft.value -= 1
                game.hp.value = (game.hp.value + healPerTick).coerceAtLeast(game.maxHp)
            }
            pushLog(game, "regen end")
        }
    }
    fun applyStun(ticks: Int, intervalMs: Long){
        stunJob?.cancel()
        game.stunTickLeft.value += ticks
        pushLog(game, "Стан примененён на ${game.playerId.value} продолжительность $ticks тиков")
        stunJob = scope.launch {
            while (isActive && game.stunTickLeft.value > 0){
                delay(intervalMs)
                game.stunTickLeft.value -= 1
                pushLog(game, "Стан тик: ${game.stunTickLeft.value} осталось")

        }
        pushLog(game, "stun end")
        }
    }
            
    fun cancelPoison(){
        poisonJob?.cancel()
        poisonJob = null
        game.poisonTicksLeft.value = 0
        pushLog(game, "эффект яда снят")
    }
    fun cancelRegen(){
        regenJob?.cancel()
        regenJob = null
        game.regenTicksLeft.value = 0
        pushLog(game, "эффект регена снят")
    }
    fun cancelStun(){
        stunJob?.cancel()
        stunJob = null
        game.stunTickLeft.value = 0
        pushLog(game, "эффект стана снят")
    }
}

class CooldownManager(
    private val game: GameState,
    private val scope: kotlinx.coroutines.CoroutineScope
){
    private var cooldownJob:Job? = null
    fun startAttackCooldown(totalMs: Long){
        cooldownJob?.cancel()
        game.attackCooldownMsLeft.value = totalMs
        pushLog(game, "кулдаун атаки: ${totalMs}")

        cooldownJob = scope.launch {
            val step = 100L
            while (isActive && game.attackCooldownMsLeft.value > 0L){
                delay(step)
                game.attackCooldownMsLeft.value = (game.attackCooldownMsLeft.value - step ).coerceAtLeast(0L)
            }
            pushLog(game, "иибаш")
        }
    }
    fun canAttack():Boolean{
        return game.attackCooldownMsLeft.value <= 0L
    }

}

fun main() = KoolApplication {
    val game = GameState(


    )

    addScene {
        defaultOrbitCamera()

        addColorMesh {
            generate { cube { colored() } }
            shader = KslPbrShader {
                color { vertexColor() }
                metallic(0.7f)
                roughness(0.4f)
            }
            onUpdate { transform.rotate(45f.deg * Time.deltaT, Vec3f.X_AXIS) }
        }

        lighting.singleDirectionalLight {
            setup(Vec3f(-1f, -1f, -1f))
            setColor(Color.WHITE, 5f)
        }
        val effects = EffectManager(game, coroutineScope)
        val cooldowns = CooldownManager(game, coroutineScope)

        SharedActions.effects = effects
        SharedActions.cooldown = cooldowns
    }
    addScene {
        setupUiScene(ClearColorLoad)

        addPanelSurface {
            modifier

                .align(AlignmentX.Start, AlignmentY.Top)
                .margin(16.dp)
                .background(RoundRectBackground(Color(0f, 0f, 0f, 0.6f), 14.dp))
            Column {
                Text("player:${game.playerId.use()}"){}
                Text("HP:${game.hp.use()}"){
                    modifier.margin(bottom = sizes.gap)
                }
                Text ("Тики яда: ${game.poisonTicksLeft.use()}"){}
                Text ("Тики Стана: ${game.stunTickLeft.use()}"){}
                Text ("Тики регена: ${game.regenTicksLeft.use()}"){
                    modifier.margin(bottom = sizes.gap)
                }
                Text ("КД: ${game.attackCooldownMsLeft.use()}"){
                    modifier.margin(bottom = sizes.gap)
                }
                Row {
                    Button ("Яд +5"){
                        modifier.margin(end = 8.dp).onClick{
                            SharedActions.effects?.applyPoison(
                                5,
                                2,
                                1000L
                            )
                        }
                    }

                Button("Отмена яда"){
                    modifier.margin(end = 8.dp).onClick{
                        SharedActions.effects?.cancelPoison()
                    }
                }
                Button ("Реген +5"){
                    modifier.onClick {
                        SharedActions.effects?.applyRegen(
                            5,
                            1,
                            1000L
                        )
                        }
                    }
                Button ("Стан +3"){
                    modifier.margin(end = 8.dp).onClick{
                        SharedActions.effects?.applyStun(
                            3,
                            1000L
                        )
                    }
                }
                Button ("снять стан"){
                    modifier.onClick{
                        SharedActions.effects?.cancelStun()
                    }
                }
                }
                Row {
                    modifier.margin(top = sizes.smallGap)
                Button("Отмена регена"){
                    modifier.onClick{
                        SharedActions.effects?.cancelRegen()
                        }
                    }
                }
                Row{
                    modifier.margin(top = sizes.gap)

                    Button("Атаковать (cooldown 1200ms)"){
                        modifier.onClick{
                            val cd = SharedActions.cooldown

                            if (cd == null){
                                pushLog(game, "CooldownManager ещё не готов")
                                return@onClick
                            }

                            if (game.stunTickLeft.use() > 0){
                                pushLog(game, "Нельзя атаковать: пЕрС в КлИнИчЕсКоМ шОкЕ")
                                pushLog(game, "осталось ${game.stunTickLeft.use()} тиков стана")
                                return@onClick

                            }

                            if (!cd.canAttack()){
                                pushLog(game, "Атаковать нельзя")
                                return@onClick
                            }

                            pushLog(game, "Атака совершена!")

                            cd.startAttackCooldown(1200L)
                        }
                    }
                }
                Text("Логи:"){modifier.margin(top = sizes.gap)}

                val lines = game.logLines.use()
                for (line in lines){
                    Text(line){modifier.font(sizes.smallText)}
                }
            }
        }
    }
}


object SharedActions{
    var effects: EffectManager?= null
    var cooldown: CooldownManager?= null

}