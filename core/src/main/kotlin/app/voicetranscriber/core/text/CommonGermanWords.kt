package app.voicetranscriber.core.text

/**
 * Frequent German words. The dictionary correction never replaces these by a
 * phonetically similar dictionary term, because doing so would very likely change
 * the meaning of what was said ("Maier" must not turn "mir" or "mehr" into a name).
 */
object CommonGermanWords {

    private val RAW = """
        der die das den dem des ein eine einer einem einen eines kein keine keinen keinem keiner
        und oder aber denn sondern doch weil dass daß ob wenn als wie wo was wer wen wem wessen warum wieso weshalb
        ich du er sie es wir ihr mich dich sich uns euch mir dir ihm ihn ihnen mein meine meinen meinem meiner
        dein deine deinen deinem deiner sein seine seinen seinem seiner unser unsere euer eure ihre ihren ihrem
        man jemand niemand alle alles allem allen etwas nichts viel viele mehr weniger wenig
        ist bin bist sind seid war waren warst wart wäre wären gewesen sein werden wird wirst wurde wurden worden würde würden
        habe hast hat haben habt hatte hatten hätte hätten gehabt kann kannst können könnt konnte konnten könnte könnten
        muss musst müssen müsst musste mussten müsste soll sollst sollen sollt sollte sollten will willst wollen wollt wollte
        darf darfst dürfen durfte mag magst mögen möchte möchtest möchten
        in im ins an am ans auf aus bei beim mit nach seit von vom vor zu zum zur über unter neben zwischen hinter durch für gegen ohne um bis ab
        nicht auch noch schon nur sehr so ja nein nee doch mal halt eben eigentlich vielleicht wirklich gerade genau einfach ganz gar
        hier da dort dann jetzt heute morgen gestern bald immer nie oft wieder gleich später früher vorher nachher
        gut schlecht groß klein neu alt lang kurz hoch tief viel wenig gern gerne lieber besser beste schön
        machen mache machst macht gemacht gehen gehe gehst geht gegangen kommen komme kommst kommt gekommen
        sagen sage sagst sagt gesagt sehen sehe siehst sieht gesehen geben gebe gibst gibt gegeben nehmen nehme nimmst nimmt
        wissen weiß weißt wisst gewusst denken denke denkst denkt finden finde findest findet gefunden
        bitte danke hallo tschüss okay ok genau klar super
        mann frau kind kinder leute tag tage woche jahr jahre zeit uhr stunde minute minuten sekunden
        haus hause arbeit geld auto essen wasser bahn zug stadt weg straße schule
        eins zwei drei vier fünf sechs sieben acht neun zehn elf zwölf hundert tausend erste ersten zweite
        mehr meer mir wir hier vier tier dir mir mal mail mehl wohl voll will viel fiel fühl
        dann denn wann wenn man mann den denn dem kann kam kamm nah nach noch nicht nichts
        euro prozent ende anfang frage fragen antwort sache sachen ding dinge teil teile
        rein raus rauf runter drin dran drauf darum davon dazu dafür dabei damit danach daran darauf
        welche welcher welches welchen jeder jede jedes jeden diese dieser dieses diesen diesem jene
        selbst selber beide beiden andere anderen anderer anderes sonst also trotzdem deshalb dafür
        """

    val WORDS: Set<String> = RAW.split(Regex("\\s+")).filter { it.isNotBlank() }
        .map { Tokens.normalize(it) }.toHashSet()

    fun contains(word: String): Boolean = Tokens.normalize(word) in WORDS
}
