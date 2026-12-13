package com.walkie.talkie;

/** Clean jokes, a new one each day. Plain Java. */
final class Jokes {
    private static final String[] EN = {
            "Why did the walkie-talkie go to school?\nTo improve its reception.",
            "What do you call a sleeping bull?\nA bulldozer.",
            "Why don't eggs tell jokes?\nThey'd crack each other up.",
            "What did the ocean say to the beach?\nNothing, it just waved.",
            "Why did the scarecrow win an award?\nHe was outstanding in his field.",
            "I told my phone I needed space.\nIt opened a new tab.",
            "What do you call cheese that isn't yours?\nNacho cheese.",
            "Why can't you trust stairs?\nThey're always up to something.",
            "What did one wall say to the other?\nI'll meet you at the corner.",
            "Why did the banana go to the doctor?\nIt wasn't peeling well.",
            "What do you call a bear with no teeth?\nA gummy bear.",
            "Why did the bicycle fall over?\nIt was two tired.",
            "What's a pirate's favorite letter?\nYou'd think R, but it's the C.",
            "How does a penguin build its house?\nIgloos it together.",
            "Why do cows wear bells?\nBecause their horns don't work.",
            "What do you call a fake noodle?\nAn impasta.",
            "Why did the coffee file a police report?\nIt got mugged.",
            "What did the left eye say to the right eye?\nBetween you and me, something smells.",
            "Why was the math book sad?\nIt had too many problems.",
            "What do you call a dinosaur that never gives up?\nA try-try-try-ceratops.",
            "How do you organize a space party?\nYou planet.",
            "Why did the tomato blush?\nIt saw the salad dressing.",
            "What do you get when you cross a snowman and a dog?\nFrostbite.",
            "Why did the cookie go to the doctor?\nIt felt crumby.",
    };

    private static final String[] ES = {
            "¿Qué le dice un techo a otro techo?\nTe echo de menos.",
            "¿Por qué los pájaros vuelan al sur?\nPorque caminando tardarían mucho.",
            "¿Qué hace una abeja en el gimnasio?\n¡Zum-ba!",
            "¿Por qué el libro de matemáticas estaba triste?\nPorque tenía muchos problemas.",
            "¿Qué le dice el número 3 al número 30?\nPara ser como yo, tienes que ser sincero.",
            "¿Cuál es el colmo de un electricista?\nQue su mujer se llame Luz y sus hijos le sigan la corriente.",
            "¿Cómo se despiden los químicos?\nÁcido un placer.",
            "¿Qué le dice un semáforo a otro?\nNo me mires que me pongo rojo.",
            "¿Cuál es el café más peligroso del mundo?\nEl ex-preso.",
            "¿Qué le dice un cero a un ocho?\nQué lindo cinturón.",
            "¿Qué hace una vaca cuando sale el sol?\nSombra.",
            "¿Qué le dice una pared a otra?\nNos vemos en la esquina.",
            "¿Cuál es el animal más antiguo?\nLa cebra, porque está en blanco y negro.",
            "¿Qué le dice un gusano a otro?\nVoy a dar una vuelta a la manzana.",
            "¿Por qué los esqueletos no pelean entre ellos?\nPorque no tienen agallas.",
    };
    private Jokes() {
    }

    static int count(boolean spanish) {
        return (spanish ? ES : EN).length;
    }

    /** The joke for a number, which wraps around, so the day count or a random pick both work. */
    static String get(int number, boolean spanish) {
        String[] all = spanish ? ES : EN;
        return all[Math.floorMod(number, all.length)];
    }
}
