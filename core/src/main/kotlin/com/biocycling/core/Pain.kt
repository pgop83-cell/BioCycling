package com.biocycling.core

enum class PainGroup(val label: String) {
    KNEE("Rodilla"),
    UPPER("Espalda, cuello y brazos"),
    CONTACT("Sillín y cadera"),
    FOOT("Pierna y pie"),
}

enum class PainZone(val label: String, val group: PainGroup) {
    KNEE_FRONT("Delante de la rodilla", PainGroup.KNEE),
    KNEE_BUMP("Bulto bajo la rodilla", PainGroup.KNEE),
    KNEE_BACK("Detrás de la rodilla", PainGroup.KNEE),
    KNEE_OUTER("Lado de fuera de la rodilla", PainGroup.KNEE),
    KNEE_INNER("Lado de dentro de la rodilla", PainGroup.KNEE),
    LOWER_BACK("Zona lumbar", PainGroup.UPPER),
    NECK("Cuello", PainGroup.UPPER),
    SHOULDERS("Hombros", PainGroup.UPPER),
    HANDS("Manos y muñecas", PainGroup.UPPER),
    SADDLE("Zona del sillín", PainGroup.CONTACT),
    HIP("Cadera o ingle", PainGroup.CONTACT),
    CALF("Gemelos y tendón de Aquiles", PainGroup.FOOT),
    HEEL("Talón", PainGroup.FOOT),
    FOOT("Planta o dedos del pie", PainGroup.FOOT),
}

enum class Direction { UP, DOWN, SHORTER, LONGER, FORWARD, BACK, CHECK }

/** Ajuste de la bici relacionado con un dolor. */
data class PainFix(val component: Component, val direction: Direction, val text: String)

/** Ejercicios de las guías; la app dibuja cada uno. */
enum class Exercise(val title: String, val dose: String, val how: String) {
    WALL_SIT("La silla invisible", "5 veces 20 segundos", "Espalda en la pared y baja como si te sentaras. Para si duele."),
    BRIDGE("El puente", "3 series de 12", "Tumbado, sube la cadera apretando el culete y baja despacio."),
    QUAD_STRETCH("El flamenco", "30 segundos por pierna", "De pie, lleva el talón hacia atrás con la mano. Suave, sin tirones."),
    HAMSTRING_STRETCH("Toca tu pie", "30 segundos por pierna", "Sentado con una pierna estirada, acerca el pecho sin encorvarte."),
    SIDE_LEG_RAISE("La tijera", "3 series de 12", "Tumbado de lado, sube la pierna de arriba recta y bájala despacio."),
    CLAMSHELL("La almeja", "3 series de 12", "De lado con los pies juntos, abre la rodilla de arriba."),
    MIRROR_SQUAT("Sentadilla de espejo", "3 series de 10", "Baja un poco mirando que las rodillas no se junten."),
    PLANK("La tabla", "4 veces 15 segundos", "Cuerpo recto como una tabla. Que no se hunda la barriga."),
    CAT_CAMEL("Gato y camello", "10 veces, despacio", "A cuatro patas, curva la espalda hacia arriba y luego hacia abajo."),
    HIP_FLEXOR("El caballero", "30 segundos por lado", "Una rodilla en el suelo, lleva la cadera hacia delante."),
    CHIN_TUCK("La tortuga", "10 veces", "Lleva la barbilla hacia atrás, como si hicieras papada."),
    SHOULDER_BLADES("Alas juntas", "3 series de 10", "Junta los omóplatos por detrás y suelta."),
    BAND_ROW("Remar con goma", "3 series de 12", "Tira de la goma hacia la barriga con los codos pegados."),
    OPEN_HANDS("Estrella y puño", "10 veces en cada parada", "Abre la mano como una estrella y ciérrala. Luego gira las muñecas."),
    CALF_STRETCH("Empuja la pared", "30 segundos por pierna", "Una pierna atrás con el talón pegado al suelo."),
    HEEL_RAISE("De puntillas", "3 series de 10", "Sube de puntillas y baja contando hasta tres. Sin dolor."),
    FOOT_BALL("Pelota bajo el pie", "2 minutos por pie", "Haz rodar una pelota pequeña bajo la planta."),
}

data class PainGuide(
    val zone: PainZone,
    val summary: String,
    val fixes: List<PainFix>,
    val habits: List<String>,
    val exercises: List<Exercise>,
    /** Lo específico de niños y adolescentes. */
    val growing: String?,
    val seeDoctor: String,
    /** Si es true, en menores se recomienda consulta antes que ajustes. */
    val doctorFirstForMinors: Boolean = false,
    val sources: List<Source>,
)

/** Señales de alarma: con una sola se para y se consulta. */
enum class RedFlag(val question: String, val urgent: Boolean) {
    CANNOT_BEAR("No puede apoyar la pierna o le cuesta caminar", true),
    SUDDEN("Dolor repentino y fuerte de cadera, muslo o rodilla", true),
    FEVER("Tiene fiebre o se encuentra mal", true),
    DEFORMITY("La zona está deformada tras una caída", true),
    NUMB_WEAK("Pérdida de fuerza, o problemas para orinar", true),
    LIMP("Cojea, aunque sea poco", false),
    NIGHT("El dolor le despierta por la noche", false),
    SWELLING("La articulación está hinchada, roja o caliente", false),
    NUMB_PERSISTS("El hormigueo sigue horas después de bajar de la bici", false),
    LASTING("Dura más de dos semanas aunque haya bajado el ritmo", false),
}

enum class Triage { CONTINUE, SEE_DOCTOR, URGENT }

object PainAdvisor {
    fun triage(flags: Set<RedFlag>): Triage = when {
        flags.any { it.urgent } -> Triage.URGENT
        flags.isNotEmpty() -> Triage.SEE_DOCTOR
        else -> Triage.CONTINUE
    }

    fun guide(zone: PainZone): PainGuide = guides.first { it.zone == zone }

    /** Si corregir [delta] va en el mismo sentido que el arreglo propuesto para ese dolor. */
    fun agrees(fix: PainFix, c: Component, delta: Double): Boolean = when (c) {
        Component.SADDLE_HEIGHT -> (delta > 0 && fix.direction == Direction.UP) || (delta < 0 && fix.direction == Direction.DOWN)
        // La diferencia de altura es "cm por debajo": negativa significa subir el manillar.
        Component.BAR_HEIGHT -> delta < 0 && fix.direction == Direction.UP
        Component.REACH, Component.CRANK -> (delta < 0 && fix.direction == Direction.SHORTER) || (delta > 0 && fix.direction == Direction.LONGER)
        Component.SETBACK -> (delta > 0 && fix.direction == Direction.BACK) || (delta < 0 && fix.direction == Direction.FORWARD)
        Component.BAR_WIDTH -> true
        else -> false
    }

    /** Cruza el dolor con el estudio de la bici y devuelve lo que coincide. */
    fun matches(guide: PainGuide, fit: FitResult): List<String> = guide.fixes.mapNotNull { fix ->
        val r = fit[fix.component] ?: return@mapNotNull null
        val delta = r.delta ?: return@mapNotNull null
        if (r.status == Status.OK) return@mapNotNull null
        if (agrees(fix, r.component, delta)) "${r.component.label}: ahora ${r.current}, recomendado ${r.target}. ${r.action}" else null
    }

    private const val STEP = "Cambia una sola cosa cada vez, 5 mm como mucho, y espera dos o tres salidas."

    val loadAdvice = listOf(
        "No subas las horas semanales más de un 10-20 % de una semana a otra.",
        "Al menos un día de descanso completo por semana, mejor dos en los más pequeños.",
        "Dos o tres meses al año de otros deportes o juego libre, repartidos como queráis.",
        "En un estirón, baja la carga: los huesos crecen antes de que los músculos se adapten.",
    )

    val guides: List<PainGuide> = listOf(
        PainGuide(
            PainZone.KNEE_FRONT,
            "Es la molestia más frecuente del ciclista. Suele venir de una rodilla que trabaja muy doblada o de marchas demasiado duras.",
            listOf(
                PainFix(Component.SADDLE_HEIGHT, Direction.UP, "Sillín bajo: súbelo hasta que la rodilla quede en su rango con el pedal abajo. $STEP"),
                PainFix(Component.SETBACK, Direction.BACK, "Sillín muy adelantado: si la rodilla sobrepasa el eje del pedal, retrásalo."),
                PainFix(Component.CRANK, Direction.SHORTER, "Bielas largas: doblan más la rodilla arriba. En niños es un motivo habitual."),
            ),
            listOf("Marchas más ligeras, con cadencia por encima de 70 rpm.", "Evita cuestas largas y sprints hasta que pasen dos salidas sin dolor.", "Calienta 10 minutos suave."),
            listOf(Exercise.WALL_SIT, Exercise.BRIDGE, Exercise.QUAD_STRETCH),
            "Si duele justo en la punta de abajo de la rótula entre los 10 y los 13 años, puede ser una irritación por crecimiento (Sinding-Larsen-Johansson). Se resuelve bajando la carga.",
            "Si no mejora en dos semanas con menos carga, o si la rodilla se bloquea o falla.",
            sources = listOf(Source.KNEE_PAIN, Source.BINI_REVIEW, Source.AAFP),
        ),
        PainGuide(
            PainZone.KNEE_BUMP,
            "Dolor en el hueso que sobresale bajo la rótula. En niños que crecen suele ser Osgood-Schlatter: el tendón tira de un hueso todavía blando. Un fisioterapeuta puede guiarle el fortalecimiento.",
            listOf(
                PainFix(Component.SADDLE_HEIGHT, Direction.UP, "Un sillín bajo aumenta el tirón del tendón: comprueba que no esté por debajo de su rango."),
                PainFix(Component.CRANK, Direction.SHORTER, "Bielas acordes a su pierna para no doblar tanto la rodilla."),
            ),
            listOf("Baja la carga hasta que pueda pedalear sin dolor. No hay que aguantar.", "Reduce saltos, carreras y ponerse de rodillas.", "Hielo envuelto en un paño, 20 minutos tras la actividad."),
            listOf(Exercise.QUAD_STRETCH, Exercise.HAMSTRING_STRETCH),
            "Es típico entre los 10 y los 14 años y puede afectar a las dos rodillas. Tiene buen pronóstico, pero necesita que el pediatra lo confirme.",
            "En menores, siempre: hay que confirmar que es esto. Más aún si cojea, hay hinchazón marcada o duele en reposo.",
            doctorFirstForMinors = true,
            sources = listOf(Source.AAFP, Source.SCHN),
        ),
        PainGuide(
            PainZone.KNEE_BACK,
            "Suele aparecer cuando la pierna se estira de más en cada pedalada.",
            listOf(
                PainFix(Component.SADDLE_HEIGHT, Direction.DOWN, "Sillín alto: bájalo de 5 en 5 mm hasta que la cadera deje de balancearse."),
                PainFix(Component.SETBACK, Direction.FORWARD, "Sillín muy retrasado: también alarga la pierna. Adelántalo un poco."),
            ),
            listOf("Evita bajar mucho el talón al final de la pedalada.", "Rueda suave unos días."),
            listOf(Exercise.HAMSTRING_STRETCH, Exercise.BRIDGE),
            null,
            "Si hay un bulto, hinchazón o dolor en la pantorrilla con calor y enrojecimiento, consulta el mismo día.",
            sources = listOf(Source.BINI_REVIEW, Source.WAINWRIGHT),
        ),
        PainGuide(
            PainZone.KNEE_OUTER,
            "Roce de la banda que baja por el lado del muslo. Aparece al repetir muchas veces los últimos grados de extensión.",
            listOf(
                PainFix(Component.SADDLE_HEIGHT, Direction.DOWN, "Sillín alto: mantener la rodilla con más de 30° de flexión la aleja de la zona de roce."),
                PainFix(Component.CLEATS, Direction.CHECK, "Punta del pie girada hacia dentro: deja que el pie apunte de forma natural y usa calas con holgura."),
            ),
            listOf("Recorta el tiempo de la salida a justo antes de que aparezca el dolor.", "Evita cuestas y desarrollos duros."),
            listOf(Exercise.SIDE_LEG_RAISE, Exercise.BRIDGE),
            null,
            "Si duele también al caminar o al bajar escaleras durante más de dos semanas.",
            sources = listOf(Source.BINI_REVIEW),
        ),
        PainGuide(
            PainZone.KNEE_INNER,
            "Casi siempre tiene que ver con cómo apoya el pie en el pedal.",
            listOf(
                PainFix(Component.CLEATS, Direction.CHECK, "Punta del pie girada hacia fuera o cala sin holgura: recoloca siguiendo la posición natural del pie."),
                PainFix(Component.SADDLE_HEIGHT, Direction.DOWN, "Un sillín alto hace que la rodilla busque hacia dentro."),
            ),
            listOf("Mírale de frente: la rodilla debe subir y bajar recta, sin ir hacia el cuadro.", "Marchas ligeras."),
            listOf(Exercise.CLAMSHELL, Exercise.MIRROR_SQUAT),
            null,
            "Si hubo un golpe o un giro, si se hincha o si la rodilla se bloquea.",
            sources = listOf(Source.KNEE_PAIN, Source.BINI_REVIEW),
        ),
        PainGuide(
            PainZone.LOWER_BACK,
            "La espalda aguanta mucho rato doblada. Un manillar lejos o bajo, o un sillín alto que balancea la pelvis, la cargan.",
            listOf(
                PainFix(Component.SADDLE_HEIGHT, Direction.DOWN, "Si la cadera se balancea, baja primero el sillín."),
                PainFix(Component.BAR_HEIGHT, Direction.UP, "Sube el manillar 1 cm y prueba."),
                PainFix(Component.REACH, Direction.SHORTER, "Acorta la distancia al manillar con una potencia más corta."),
                PainFix(Component.SADDLE_TILT, Direction.DOWN, "Punta del sillín 1-3° hacia abajo: deja girar la pelvis."),
            ),
            listOf("Levántate del sillín un momento cada 10 minutos.", "Dobla desde la cadera, con la espalda larga, no encorvada.", "Marchas más ligeras en las cuestas."),
            listOf(Exercise.PLANK, Exercise.CAT_CAMEL, Exercise.HIP_FLEXOR),
            "El dolor de espalda que se repite en un niño no es normal y merece consulta aunque sea leve.",
            "Si baja por la pierna, si hay hormigueo o pérdida de fuerza, o si duele de noche.",
            doctorFirstForMinors = true,
            sources = listOf(Source.LBP_REVIEW, Source.HSS),
        ),
        PainGuide(
            PainZone.NECK,
            "Para mirar adelante con la espalda muy tumbada hay que doblar mucho el cuello hacia atrás.",
            listOf(
                PainFix(Component.BAR_HEIGHT, Direction.UP, "Sube el manillar: es lo que más descarga el cuello."),
                PainFix(Component.REACH, Direction.SHORTER, "Acerca el manillar si va estirado."),
            ),
            listOf("Codos sueltos y hombros lejos de las orejas.", "Comprueba que el casco no caiga sobre los ojos: si tapa, obliga a levantar más la cabeza.", "Cambia la posición de las manos a menudo."),
            listOf(Exercise.CHIN_TUCK, Exercise.SHOULDER_BLADES),
            null,
            "Si apareció tras una caída, o si hay hormigueo en los brazos o dolor de cabeza fuerte.",
            sources = listOf(Source.CYCLINGNEWS, Source.OSU),
        ),
        PainGuide(
            PainZone.SHOULDERS,
            "Aparece cuando los brazos sujetan el peso que debería sostener el tronco.",
            listOf(
                PainFix(Component.REACH, Direction.SHORTER, "Acerca el manillar hasta que el codo quede ligeramente doblado."),
                PainFix(Component.BAR_WIDTH, Direction.CHECK, "Manillar más ancho o más estrecho que los hombros: acércalo a su medida."),
                PainFix(Component.SADDLE_TILT, Direction.CHECK, "Si la punta del sillín cae demasiado, el cuerpo resbala y empuja con los brazos. Nivélalo."),
            ),
            listOf("Codos sueltos, nunca bloqueados.", "Agarra sin apretar."),
            listOf(Exercise.PLANK, Exercise.BAND_ROW),
            null,
            "Si hubo caída, si no puede levantar el brazo o si duele de noche.",
            sources = listOf(Source.CYCLINGNEWS, Source.OSU),
        ),
        PainGuide(
            PainZone.HANDS,
            "El hormigueo suele ser presión sobre los nervios de la palma y la muñeca doblada mucho rato.",
            listOf(
                PainFix(Component.SADDLE_TILT, Direction.CHECK, "Sillín con la punta caída: nivélalo para quitar peso de las manos."),
                PainFix(Component.BAR_HEIGHT, Direction.UP, "Sube el manillar si va muy cargado delante."),
                PainFix(Component.REACH, Direction.SHORTER, "Acércalo si llega con los brazos rectos."),
                PainFix(Component.LEVERS, Direction.CHECK, "Manetas alineadas con el antebrazo y al alcance de un dedo."),
            ),
            listOf("Cambia las manos de sitio cada pocos minutos.", "Guantes acolchados y cinta o puños en buen estado.", "Baja un poco la presión de los neumáticos, dentro de lo que marca la cubierta."),
            listOf(Exercise.OPEN_HANDS, Exercise.PLANK),
            null,
            "Si el hormigueo no se va al bajar de la bici o pierde fuerza en los dedos.",
            sources = listOf(Source.OSU),
        ),
        PainGuide(
            PainZone.SADDLE,
            "Rozaduras, presión o adormecimiento. El adormecimiento nunca es normal: hay que corregirlo.",
            listOf(
                PainFix(Component.SADDLE_TILT, Direction.DOWN, "Quita cualquier inclinación hacia arriba. Prueba 1-3° con la punta hacia abajo."),
                PainFix(Component.SADDLE_HEIGHT, Direction.DOWN, "Un sillín alto obliga a buscar los pedales y roza."),
                PainFix(Component.REACH, Direction.SHORTER, "Si va estirado, apoya la zona blanda en lugar de los huesos."),
            ),
            listOf("Culote con badana, sin ropa interior debajo, limpio en cada salida.", "Levántate del sillín cada 10 minutos.", "El sillín debe tener la anchura de sus huesos de sentarse. Los niños necesitan sillín de niño, no uno de adulto."),
            emptyList(),
            "A muchos niños les da vergüenza contarlo. Pregúntaselo con naturalidad y en privado.",
            "Si el adormecimiento dura después de bajar, si hay sangre al orinar o heridas que no curan.",
            sources = listOf(Source.OSU),
        ),
        PainGuide(
            PainZone.HIP,
            "La cadera trabaja muy cerrada cuando el manillar está bajo o las bielas son largas.",
            listOf(
                PainFix(Component.CRANK, Direction.SHORTER, "Bielas más cortas: abren la cadera arriba."),
                PainFix(Component.BAR_HEIGHT, Direction.UP, "Sube el manillar para abrir el ángulo con el tronco."),
                PainFix(Component.SADDLE_HEIGHT, Direction.CHECK, "Comprueba la altura del sillín con la cámara."),
            ),
            listOf("Descansa hasta que pase el dolor y vuelve poco a poco."),
            listOf(Exercise.HIP_FLEXOR, Exercise.BRIDGE),
            "En niños y adolescentes, el dolor de cadera, ingle o muslo puede venir del propio hueso en crecimiento, y a veces se nota solo en la rodilla. No lo trates como un problema de ajuste hasta que lo vea un médico.",
            "En menores, siempre y pronto. Si cojea o le duele de repente, acude a urgencias.",
            doctorFirstForMinors = true,
            sources = listOf(Source.AAFP, Source.NHS_LIMP, Source.BURRUS),
        ),
        PainGuide(
            PainZone.CALF,
            "El tendón sufre cuando el tobillo trabaja de más para llegar al pedal o para empujar marchas duras.",
            listOf(
                PainFix(Component.SADDLE_HEIGHT, Direction.DOWN, "Si pedalea de puntillas, el sillín está alto."),
                PainFix(Component.CLEATS, Direction.CHECK, "El eje del pedal bajo la zona ancha del pie, no bajo los dedos. Retrasar un poco la cala descarga el tendón."),
            ),
            listOf("Marchas ligeras y nada de esprintar de pie unos días.", "Calienta bien, sobre todo con frío."),
            listOf(Exercise.CALF_STRETCH, Exercise.HEEL_RAISE),
            null,
            "Si notó un chasquido, no puede ponerse de puntillas o la pantorrilla está caliente e hinchada.",
            sources = listOf(Source.HSS),
        ),
        PainGuide(
            PainZone.HEEL,
            "En niños suele ser la enfermedad de Sever: irritación del hueso del talón donde se une el tendón.",
            listOf(
                PainFix(Component.CLEATS, Direction.CHECK, "Pie bien colocado sobre el eje y zapatilla de su número."),
                PainFix(Component.SADDLE_HEIGHT, Direction.DOWN, "Evita que tenga que estirar el pie para llegar."),
            ),
            listOf("La bici suele tolerarse mejor que correr o saltar: reduce esas actividades.", "Talonera acolchada en el calzado de diario."),
            listOf(Exercise.CALF_STRETCH),
            "Empeora en los estirones y al empezar la temporada. Se cura solo al terminar de crecer el hueso, pero hay que bajar la carga.",
            "Si no mejora al bajar la actividad, o si duele al apretar un punto del hueso tras un golpe.",
            sources = listOf(Source.AAFP),
        ),
        PainGuide(
            PainZone.FOOT,
            "Ardor, dolor bajo los dedos u hormigueo. Casi siempre es presión de la zapatilla o de la cala.",
            listOf(
                PainFix(Component.CLEATS, Direction.CHECK, "Retrasa la cala unos milímetros para repartir la presión."),
                PainFix(Component.SADDLE_HEIGHT, Direction.CHECK, "Un sillín mal ajustado carga la planta: verifica la altura con la cámara."),
            ),
            listOf("Afloja la zapatilla: el pie se hincha al pedalear.", "En niños comprueba el número cada tres meses.", "Marchas más ligeras."),
            listOf(Exercise.FOOT_BALL),
            null,
            "Si el hormigueo no desaparece al descalzarse o hay una herida que no cura.",
            sources = listOf(Source.HSS, Source.OSU),
        ),
    )
}
