package com.walkie.talkie;

import java.util.Random;

/** Silly made-up call signs such as "Spicy Burrito". Plain Java. */
final class CallSign {
    private static final String[] ADJ_EN = {"Spicy", "Sneaky", "Mighty", "Funky", "Turbo", "Cosmic", "Grumpy",
            "Sleepy", "Lucky", "Wobbly", "Crispy", "Fuzzy", "Jolly", "Rowdy", "Zippy", "Brave", "Silly", "Atomic",
            "Ninja", "Royal", "Captain", "Nacho", "Giga", "Secret"};
    private static final String[] NOUN_EN = {"Burrito", "Penguin", "Waffle", "Pickle", "Walrus", "Falcon", "Noodle",
            "Badger", "Muffin", "Taco", "Llama", "Potato", "Raccoon", "Banana", "Wizard", "Pirate", "Dragon",
            "Cactus", "Donkey", "Moose", "Otter", "Pancake", "Ranger", "Rocket"};
    private static final String[] NOUN_ES = {"Burrito", "Pingüino", "Taco", "Pepinillo", "Halcón", "Fideo", "Tejón",
            "Mapache", "Plátano", "Mago", "Pirata", "Dragón", "Cactus", "Burro", "Alce", "Nutria", "Panqueque",
            "Cohete", "Arepa", "Guacamayo", "Chigüire", "Cachapa", "Morrocoy", "Zamuro"};
    private static final String[] ADJ_ES = {"Picante", "Astuto", "Poderoso", "Loco", "Turbo", "Cósmico", "Gruñón",
            "Dormilón", "Suertudo", "Crujiente", "Peludo", "Alegre", "Bravo", "Atómico", "Ninja", "Real", "Secreto",
            "Veloz", "Fino", "Bacán", "Chévere", "Gigante", "Rumbero", "Capitán"};

    private CallSign() {
    }

    /** At most 20 characters, which is all a call sign can be. */
    static String make(Random random, boolean spanish) {
        String[] adjectives = spanish ? ADJ_ES : ADJ_EN;
        String[] nouns = spanish ? NOUN_ES : NOUN_EN;
        for (int tries = 0; tries < 50; tries++) {
            String adjective = adjectives[random.nextInt(adjectives.length)];
            String noun = nouns[random.nextInt(nouns.length)];
            String name = spanish ? noun + " " + adjective : adjective + " " + noun;
            if (name.length() <= 20) return name;
        }
        return spanish ? "Burrito Loco" : "Spicy Burrito";
    }
}
