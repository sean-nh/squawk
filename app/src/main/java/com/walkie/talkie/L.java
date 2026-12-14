package com.walkie.talkie;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Words on screen. The app is written in English; this turns a phrase into Spanish when the phone is set to
 * Spanish (or the person picks it under Options). A phrase it does not know stays English, so nothing is ever
 * blank. Plain Java, so it can be tested on a PC. More languages can be added the same way.
 */
final class L {
    /** 0 follows the phone, 1 English, 2 Spanish. */
    static final int AUTO = 0, ENGLISH = 1, SPANISH = 2;

    private static volatile boolean spanish;

    private L() {
    }

    static void use(int mode, String phoneLanguage) {
        spanish = mode == SPANISH || (mode == AUTO && "es".equals(phoneLanguage));
    }

    static void use(int mode) {
        use(mode, Locale.getDefault().getLanguage());
    }

    static boolean isSpanish() {
        return spanish;
    }

    private static final class Rule {
        final Pattern pattern;
        final Function<Matcher, String> make;

        Rule(String regex, Function<Matcher, String> make) {
            this.pattern = Pattern.compile(regex, Pattern.DOTALL);
            this.make = make;
        }
    }

    private static final Map<String, String> ES = new HashMap<>();
    private static final List<Rule> RULES = new ArrayList<>();

    private static void p(String en, String es) {
        ES.put(en, es);
    }

    private static void r(String regex, Function<Matcher, String> make) {
        RULES.add(new Rule(regex, make));
    }

    /** The phrase in the chosen language. */
    static String t(String en) {
        if (!spanish || en == null || en.isEmpty()) return en;
        return translate(en);
    }

    private static String translate(String en) {
        String exact = ES.get(en);
        if (exact != null) return exact;
        for (Rule rule : RULES) {
            Matcher m = rule.pattern.matcher(en);
            if (m.matches()) return rule.make.apply(m);
        }
        if (en.indexOf('\n') >= 0) {
            String[] lines = en.split("\n", -1);
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < lines.length; i++) {
                if (i > 0) out.append('\n');
                out.append(lines[i].isEmpty() ? "" : translate(lines[i]));
            }
            return out.toString();
        }
        String[] sentences = en.split("(?<=[.!?]) +");
        if (sentences.length > 1) {
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < sentences.length; i++) {
                if (i > 0) out.append(' ');
                out.append(translate(sentences[i]));
            }
            return out.toString();
        }
        return en;
    }

    static {
        // ---- the setup screen ----
        p("YOU", "TÚ");
        p("PASSWORD", "CONTRASEÑA");
        p("SAVED CHANNELS", "CANALES GUARDADOS");
        p("OPTIONS", "OPCIONES");
        p("CHANNEL", "CANAL");
        p("RELAY", "RELÉ");
        p("Your call sign", "Tu nombre de radio");
        p("e.g. Maverick", "ej. Maverick");
        p("Family password", "Contraseña familiar");
        p("12 or more characters", "12 o más caracteres");
        p("Channel name (capitals don't matter)", "Nombre del canal (las mayúsculas no importan)");
        p("e.g. family", "ej. familia");
        p("Relay address", "Dirección del relé");
        p("from your relay's overview page", "de la página de resumen de tu relé");
        p("Relay username", "Usuario del relé");
        p("Relay password", "Contraseña del relé");
        p("Channel passphrase", "Contraseña del canal");
        p("Type the family password everyone will use", "Escribe la contraseña familiar que usarán todos");
        p("Everyone types the same one.", "Todos escriben la misma.");
        p("Capitals, spaces and dashes don't matter.", "Las mayúsculas, los espacios y los guiones no importan.");
        p("Show passwords", "Mostrar contraseñas");
        p("Make a strong one", "Crear una segura");
        p("Write it down: everyone types this same password.", "Anótala: todos escriben esta misma contraseña.");
        p("Switch to one password", "Cambiar a una sola contraseña");
        p("CONNECT", "CONECTAR");
        p("Advanced settings", "Ajustes avanzados");
        p("Hide advanced settings", "Ocultar ajustes avanzados");
        p("Paste invite", "Pegar invitación");
        p("Separate relay password", "Contraseña de relé aparte");
        p("Copy relay password", "Copiar contraseña del relé");
        p("Only for whoever runs the relay: set the relay login's password to this, once.",
                "Solo para quien administra el relé: pon esta contraseña en el usuario del relé, una sola vez.");
        p("Relay password copied.", "Contraseña del relé copiada.");
        p("Paste it into your relay's login.", "Pégala en el usuario de tu relé.");
        p("This phone could not make the relay password", "Este celular no pudo crear la contraseña del relé");
        p("Copy an invite message first, then tap Paste invite",
                "Copia primero un mensaje de invitación y luego toca Pegar invitación");
        p("Invite loaded.", "Invitación cargada.");
        p("Add your name and connect.", "Agrega tu nombre y conecta.");
        p("Type your name, then tap Connect", "Escribe tu nombre y toca Conectar");
        p("Your name, e.g. Maverick", "Tu nombre, ej. Maverick");
        p("Push to talk, any distance", "Pulsa y habla, sin límites");

        // ---- options ----
        p("Vibrate when someone talks", "Vibrar cuando alguien habla");
        p("Volume-down or headset button talks", "El botón de bajar volumen o el de los audífonos habla");
        p("Radio clicks when a voice starts and ends", "Clics de radio cuando empieza y termina una voz");
        // ---- passwords, nicknames, streaks and clips (added with 6.9) ----
        p("Connect first, then make a new password", "Conéctate primero y luego crea una contraseña nueva");
        p("With a separate relay password, type a new passphrase on the setup screen and tell everyone",
                "Con una contraseña de relé aparte, escribe una contraseña nueva en la pantalla de inicio y avísales a todos");
        p("New password for everyone?", "¿Contraseña nueva para todos?");
        p("This makes a new password and a new link.", "Esto crea una contraseña nueva y un enlace nuevo.");
        p("Only people who tap the new link stay with you.", "Solo se quedan contigo quienes toquen el enlace nuevo.");
        p("Anyone you do not send it to is left out.", "Quien no reciba el enlace se queda fuera.");
        r("Everyone needs the newest Squawk \\(v(.*)\\)\\.", m -> "Todos necesitan el Squawk más nuevo (v" + m.group(1) + ").");
        p("Make new password", "Crear contraseña nueva");
        p("New password ready", "Contraseña nueva lista");
        p("You are on the new password now.", "Ya estás con la contraseña nueva.");
        p("Send the new link to the people you want to keep.", "Envía el enlace nuevo a quienes quieras conservar.");
        p("You can send it again later with Invite.", "Puedes enviarlo otra vez después con Invitar.");
        p("Not now", "Ahora no");
        p("Share link", "Compartir enlace");
        p("Pick a picture", "Elegir una imagen");
        p("Give a nickname", "Poner un apodo");
        p("A nickname, e.g. Grandpa", "Un apodo, ej. Abuelo");
        r("Nickname for (.+)", m -> "Apodo para " + m.group(1));
        p("Only you see it, on this phone.", "Solo tú lo ves, en este teléfono.");
        p("Leave it empty to use their own name.", "Déjalo vacío para usar su propio nombre.");
        r("🔥 (\\d+) days in a row", m -> "🔥 " + m.group(1) + " días seguidos");
        r("🔥(\\d+)d · (.*)", m -> "🔥" + m.group(1) + "d · " + t(m.group(2)));
        p("Hidden until the next version", "Oculto hasta la próxima versión");
        p("Name your clip", "Ponle nombre al clip");
        p("A name, e.g. Big laugh", "Un nombre, ej. Gran risa");
        p("Skip", "Omitir");
        p("Listen", "Escuchar");
        p("Keep Squawk listening", "Mantén a Squawk escuchando");
        p("To hear your friends while the screen is off, allow Squawk to run in the background.",
                "Para oír a tus amigos con la pantalla apagada, permite que Squawk funcione en segundo plano.");
        p("Tap Continue, then Allow.", "Toca Continuar y luego Permitir.");
        p("Continue", "Continuar");
        p("Stop by itself if I forget to tap again", "Parar solo si me olvido de tocar otra vez");
        p("Stopped by itself because it was quiet", "Se detuvo solo porque había silencio");
        p("Delete clips...", "Borrar clips...");
        p("Delete which clip?", "¿Cuál clip borrar?");
        p("Delete all of them", "Borrar todos");
        p("Clip deleted", "Clip borrado");
        p("Saved", "Guardado");
        p("Keep the screen on while Squawk is open", "Mantener la pantalla encendida mientras Squawk esté abierto");
        // ---- 6.8 ----
        p("New password for everyone", "Contraseña nueva para todos");
        p("New password", "Contraseña nueva");
        p("🎲 Random call sign", "🎲 Nombre de radio al azar");
        p("Quiet hours", "Horas de silencio");
        p("Off", "Apagado");
        p("10 pm to 7 am", "10 pm a 7 am");
        p("9 pm to 8 am", "9 pm a 8 am");
        p("11 pm to 6 am", "11 pm a 6 am");
        p("Quiet hours: voices from others are kept for Replay and nothing buzzes.",
                "Horas de silencio: las voces de otros se guardan para Repetir y nada vibra.");
        p("Quiet hours: tap Replay to catch up", "Horas de silencio: toca Repetir para ponerte al día");
        p("Quiet hours: tap More, then Replay, to hear", "Horas de silencio: toca Más y luego Repetir para oír");
        p("Tell me when a newer Squawk is ready", "Avísame cuando haya un Squawk más nuevo");
        r("Squawk (.+) is ready: tap to get it", m -> "Squawk " + m.group(1) + " está listo: toca para obtenerlo");
        p("Joke of the day", "Chiste del día");
        p("Another one", "Otro");
        p("Close", "Cerrar");
        p("🎙 My clips...", "🎙 Mis clips...");
        p("My clips", "Mis clips");
        r("▶ Clip (\\d+)", m -> "▶ Clip " + m.group(1));
        p("● Record a new clip (3 seconds)", "● Grabar un clip nuevo (3 segundos)");
        p("Clips are full: delete some to record more", "Los clips están llenos: borra alguno para grabar más");
        p("Clips are full: delete some first", "Los clips están llenos: borra alguno primero");
        p("Delete my clips", "Borrar mis clips");
        p("Delete all your clips?", "¿Borrar todos tus clips?");
        p("They are only on this phone. This cannot be undone.", "Solo están en este teléfono. No se puede deshacer.");
        p("Clips deleted", "Clips borrados");
        p("Recording...", "Grabando...");
        p("Say something fun. It stops by itself after 3 seconds.", "Di algo divertido. Se detiene solo a los 3 segundos.");
        p("Allow the microphone, then try again", "Permite el micrófono y vuelve a intentarlo");
        p("The microphone did not work. Try again", "El micrófono no funcionó. Inténtalo otra vez");
        p("That was too quiet. Try again, closer to the microphone", "Se oyó muy bajito. Inténtalo otra vez, más cerca del micrófono");
        p("Could not save: clips are full", "No se pudo guardar: los clips están llenos");
        r("Saved as Clip (\\d+)", m -> "Guardado como Clip " + m.group(1));
        p("Sent, but nobody else is on right now", "Enviado, pero no hay nadie más en línea ahora");
        p("Sent. They will be told you tried", "Enviado. Se les avisará que lo intentaste");
        p("Missed", "Perdidas");
        // ---- voice messages (added with 7.2) ----
        p("Sent. They can hear it later", "Enviado. Podrán oírlo después");
        r("Voice message from (.+) at (.*)", m -> "Mensaje de voz de " + m.group(1) + " a las " + m.group(2));
        r("Voice message from (.+) on (.*)", m -> "Mensaje de voz de " + m.group(1) + " el " + m.group(2));
        p("Leave a voice message when nobody is on", "Dejar un mensaje de voz cuando no hay nadie");
        p("It also keeps what you said, up to 20 seconds, encrypted on the relay.",
                "También guarda lo que dijiste, hasta 20 segundos, cifrado en el relé.");
        p("It is removed as soon as the other person hears it.", "Se borra en cuanto la otra persona lo oye.");
        p("You can turn this off in Options.", "Puedes apagarlo en Opciones.");
        p("• Talk when nobody is on, and what you said is kept for them as a voice message, up to 20 seconds.",
                "• Habla cuando no hay nadie y lo que dijiste se guarda para ellos como mensaje de voz, hasta 20 segundos.");
        p("• It plays when they open Squawk, and is removed as soon as it has played.",
                "• Suena cuando abren Squawk y se borra en cuanto se reproduce.");
        p("• You can turn it off in Options.", "• Puedes apagarlo en Opciones.");
        p("• Both phones need to be up to date.", "• Ambos teléfonos deben estar al día.");
        // ---- last on, update steps, what's new and check my sound (added with 7.1) ----
        r("([^\\n]+) was last on ([^\\n]+)", m -> m.group(1) + " estuvo en línea " + translate(m.group(2)));
        p("Update Squawk", "Actualizar Squawk");
        p("Download", "Descargar");
        p("1. Tap Download.", "1. Toca Descargar.");
        p("2. When it has finished, open the file called Squawk.apk from the notification, or from the Downloads app.",
                "2. Cuando termine, abre el archivo llamado Squawk.apk desde la notificación o desde la app Descargas.");
        p("3. If Android asks, allow installs from this browser, then tap Install.",
                "3. Si Android lo pide, permite instalar desde este navegador y toca Instalar.");
        p("4. Open Squawk again. Your name, password and friends stay.",
                "4. Abre Squawk otra vez. Tu nombre, contraseña y amigos se quedan.");
        r("What's new in (.+)", m -> "Novedades en " + m.group(1));
        p("• When nobody is on, the screen says when your friends were last on.",
                "• Cuando no hay nadie, la pantalla dice cuándo estuvieron tus amigos.");
        p("• Options > Check my sound shows a microphone meter and plays a test tone, so you can see what is wrong.",
                "• Opciones > Revisar mi sonido muestra un medidor del micrófono y reproduce un tono de prueba, para ver qué falla.");
        p("• Updating is now a short guide, step by step.", "• Actualizar ahora es una guía corta, paso a paso.");
        p("• Missed calls and the Seen reply work when both phones are up to date.",
                "• Las llamadas perdidas y la respuesta Visto funcionan cuando ambos teléfonos están al día.");
        p("Check my sound", "Revisar mi sonido");
        p("Play a tone", "Reproducir un tono");
        p("Say something. The bars should move.", "Di algo. Las barras deberían moverse.");
        p("Speaker: tap Play a tone. You should hear a beep.", "Altavoz: toca Reproducir un tono. Deberías oír un pitido.");
        p("I cannot hear anything yet.", "Todavía no oigo nada.");
        p("Say something.", "Di algo.");
        p("If the bars stay empty, check that Squawk may use the microphone and that nothing covers it.",
                "Si las barras siguen vacías, revisa que Squawk pueda usar el micrófono y que nada lo tape.");
        p("The microphone works, but it is very quiet.", "El micrófono funciona, pero se oye muy bajo.");
        p("Talk closer to it.", "Habla más cerca.");
        p("The microphone works.", "El micrófono funciona.");
        p("Volume is off.", "El volumen está apagado.");
        p("Turn it up with the volume buttons.", "Súbelo con los botones de volumen.");
        r("Volume: (\\d+) of (\\d+)", m -> "Volumen: " + m.group(1) + " de " + m.group(2));
        p("Finish talking first", "Termina de hablar primero");
        r("Seen: (.+) saw you tried to talk", m -> "Visto: " + m.group(1) + " vio que intentaste hablar");
        p("When they see it, a note goes back to you the same way.",
                "Cuando la ven, te llega una nota de vuelta de la misma manera.");
        r("Missed: (.+) tried to talk at (.*)", m -> "Perdido: " + m.group(1) + " intentó hablar a las " + m.group(2));
        r("Missed: (.+) tried to talk on (.*)", m -> "Perdido: " + m.group(1) + " intentó hablar el " + m.group(2));
        p("Sent. 1 other person is on", "Enviado. 1 persona más está en línea");
        r("Sent\\. (\\d+) other people are on", m -> "Enviado. " + m.group(1) + " personas más están en línea");
        p("My clips are kept only on this phone, and sent only when you tap one.",
                "Mis clips se guardan solo en este teléfono y se envían solo cuando tocas uno.");
        p("If you talk when nobody else is on, a small encrypted note that you tried is left on the relay, "
                + "so the next person to connect can be told.",
                "Si hablas cuando no hay nadie más en línea, se deja en el relé una pequeña nota cifrada de que lo "
                + "intentaste, para avisar a la siguiente persona que se conecte.");
        p("The relay cannot read it, and the next note replaces it.",
                "El relé no puede leerla, y la siguiente nota la reemplaza.");
        p("Squawk asks GitHub now and then which version is newest.",
                "Squawk le pregunta a GitHub de vez en cuando cuál es la versión más nueva.");
        p("Nothing about you is sent.", "No se envía nada sobre ti.");
        p("You can turn it off in Options.", "Puedes apagarlo en Opciones.");
        p("My voice", "Mi voz");
        p("Normal", "Normal");
        p("Robot", "Robot");
        p("Chipmunk", "Ardilla");
        p("Deep voice", "Voz grave");
        p("Cave echo", "Eco de cueva");
        p("Old radio", "Radio vieja");
        p("Tap to try the next voice. Others hear it when you talk. Your own phone stays normal.",
                "Toca para probar la siguiente voz. Los demás la oyen cuando hablas. Tu teléfono suena normal.");
        p("Tap to start and stop talking", "Tocar para empezar y dejar de hablar");
        p("Boost quiet voices", "Reforzar las voces bajas");
        p("Funny sounds button", "Botón de sonidos graciosos");
        p("Include rude sounds", "Incluir sonidos groseros");
        p("Battery settings", "Ajustes de batería");
        p("Open Settings > Apps > Squawk > Battery", "Abre Ajustes > Apps > Squawk > Batería");
        p("If messages stop arriving with the screen off, allow Squawk unrestricted battery use.",
                "Si los mensajes dejan de llegar con la pantalla apagada, permite que Squawk use la batería sin restricciones.");
        p("Colour", "Color");
        p("Amber", "Ámbar");
        p("Ice", "Hielo");
        p("Violet", "Violeta");
        p("Get the latest version", "Obtener la última versión");
        p("Install a web browser to get the latest version", "Instala un navegador web para obtener la última versión");
        p("Privacy", "Privacidad");
        p("Forget the people I have met", "Olvidar a la gente que conocí");
        p("Forget everyone?", "¿Olvidar a todos?");
        p("Removes the list of people and their pictures from this phone.",
                "Quita de este celular la lista de personas y sus imágenes.");
        p("They come back as you meet them again.", "Vuelven a aparecer cuando los encuentres otra vez.");
        p("Forget", "Olvidar");
        p("Forgotten", "Olvidados");
        p("Send a report", "Enviar un informe");
        p("Language / Idioma", "Language / Idioma");
        p("Automatic", "Automático");
        r("You have version (\\S+?)\\.( .*)?", m -> "Tienes la versión " + m.group(1) + "."
                + (m.group(2) == null ? "" : " " + translate(m.group(2).trim())));
        p("Long-press Replay for recent messages.", "Mantén presionado Repetir para ver mensajes recientes.");

        // ---- saved channels ----
        p("Save the channels you use, then join any of them with one tap.",
                "Guarda los canales que usas y únete a cualquiera con un toque.");
        p("Save this channel", "Guardar este canal");
        p("Press and hold a channel to delete it.", "Mantén presionado un canal para eliminarlo.");
        p("Saved channels need the one-password setup", "Los canales guardados necesitan la configuración de una sola contraseña");
        p("Type the password first, then save", "Escribe primero la contraseña y luego guarda");
        p("A name, e.g. Family", "Un nombre, ej. Familia");
        p("The password is kept encrypted on this phone.", "La contraseña se guarda cifrada en este celular.");
        p("Could not save: give it a name.", "No se pudo guardar: ponle un nombre.");
        r("You can keep up to (\\d+)\\.", m -> "Puedes guardar hasta " + m.group(1) + ".");
        p("Saved", "Guardado");
        p("Save", "Guardar");
        p("Tap Leave first", "Toca Salir primero");
        r("Delete \"(.*)\"\\?", m -> "¿Eliminar \"" + m.group(1) + "\"?");
        p("It is only removed from this phone.", "Solo se elimina de este celular.");
        p("Delete", "Eliminar");

        // ---- joining by link ----
        p("That link is not a valid Squawk invite", "Ese enlace no es una invitación válida de Squawk");
        p("Tap Leave first, then tap the link again", "Toca Salir primero y luego toca el enlace otra vez");
        p("Join this channel?", "¿Unirte a este canal?");
        p("The link holds the family password.", "El enlace contiene la contraseña familiar.");
        p("It will replace the one on this phone.", "Reemplazará la que está en este celular.");
        p("Join", "Unirme");
        p("Cancel", "Cancelar");
        p("OK", "OK");

        // ---- sharing ----
        p("Share join link?", "¿Compartir enlace para unirse?");
        p("Friends tap the link and are in, with nothing to type.", "Tus amigos tocan el enlace y entran, sin escribir nada.");
        p("The link holds the family password, so send it only to people you trust.",
                "El enlace contiene la contraseña familiar, así que envíalo solo a personas de confianza.");
        p("Share", "Compartir");
        p("Join me on Squawk!", "¡Únete a mí en Squawk!");
        p("Tap this link, it helps you install the app and sets up the password for you:",
                "Toca este enlace: te ayuda a instalar la app y configura la contraseña por ti:");
        p("Join me on Squawk.", "Únete a mí en Squawk.");
        r("1\\. Install it: (.*)", m -> "1. Instálala: " + m.group(1));
        p("2. Enter your name and our family password.", "2. Escribe tu nombre y nuestra contraseña familiar.");
        p("Share invite?", "¿Compartir invitación?");
        p("The invite holds your relay login and channel passphrase.",
                "La invitación contiene tu usuario del relé y la contraseña del canal.");
        p("Anyone who gets it can listen and talk, so send it only to people you trust.",
                "Quien la reciba puede escuchar y hablar, así que envíala solo a personas de confianza.");
        p("Copy this whole message, open the app, tap Advanced settings, then Paste invite.",
                "Copia todo este mensaje, abre la app, toca Ajustes avanzados y luego Pegar invitación.");
        p("Share invite", "Compartir invitación");

        // ---- the radio screen ----
        p("Replay", "Repetir");
        p("Replay last message", "Repetir el último mensaje");
        p("Mute", "Silencio");
        p("Muted", "En silencio");
        p("Mute incoming voices", "Silenciar las voces entrantes");
        p("Muted.", "En silencio.");
        p("Tap to hear voices again", "Toca para volver a oír las voces");
        p("Invite", "Invitar");
        p("Leave", "Salir");
        p("Disconnect", "Desconectar");
        p("Funny sounds", "Sonidos graciosos");
        p("Send location", "Enviar ubicación");
        p("Finding you...", "Buscándote...");
        p("CODE", "CÓDIGO");
        p("ON AIR", "AL AIRE");
        p("HOLD", "MANTÉN");
        p("TAP", "TOCA");
        p("WAIT", "ESPERA");
        p("to talk", "para hablar");
        p("is talking", "está hablando");
        p("replay", "repetición");
        p("You", "Tú");
        p("Standing by", "En espera");
        p("No one else is on yet", "Todavía no hay nadie más");
        p("No one else is on yet.", "Todavía no hay nadie más.");
        p("Muted: tap Replay to catch up", "En silencio: toca Repetir para ponerte al día");
        p("Media volume is off: turn it up", "El volumen multimedia está apagado: súbelo");
        p("Recent messages", "Mensajes recientes");
        p("Send a sound to everyone", "Enviar un sonido a todos");
        p("just now", "ahora mismo");
        p(", just now", ", ahora mismo");
        r(", (\\d+) min ago", m -> ", hace " + m.group(1) + " min");
        r("(\\d+) min ago", m -> "hace " + m.group(1) + " min");
        r("(\\d+) h ago", m -> "hace " + m.group(1) + " h");
        r("(\\d+) d ago", m -> "hace " + m.group(1) + " d");
        r(" \\(within (\\d+) m\\)", m -> " (a menos de " + m.group(1) + " m)");
        r("(\\d+) ON", m -> m.group(1) + " EN LÍNEA");
        r("(\\d+) on this channel, counting you", m -> m.group(1) + " en este canal, contigo");
        r("Channel code (.*)", m -> "Código del canal " + m.group(1));
        r("Their code must be (.*) too\\.", m -> "Su código también debe ser " + m.group(1) + ".");
        r("Standing by \\(v(.*), heard (\\d+), echo (\\d+)(?:, unreadable (\\d+))?\\)",
                m -> "En espera (v" + m.group(1) + ", oídos " + m.group(2) + ", eco " + m.group(3)
                        + (m.group(4) == null ? "" : ", ilegibles " + m.group(4)) + ")");
        r("(.+) is talking", m -> m.group(1) + " está hablando");
        r("(.+)'s location: open", m -> "Ubicación de " + m.group(1) + ": abrir");
        r("(.+), silenced", m -> m.group(1) + ", silenciado");
        r("(.+), not on now", m -> m.group(1) + ", no está conectado ahora");
        r("Last heard: (.+) at (.*)", m -> "Último en hablar: " + m.group(1) + " a las " + m.group(2));
        r("(.+) shared their location", m -> m.group(1) + " compartió su ubicación");
        r("(.+) colour, selected", m -> "Color " + t(m.group(1)) + ", seleccionado");
        r("(.+) colour", m -> "Color " + t(m.group(1)));

        // ---- people ----
        p("Pick a picture", "Elegir una imagen");
        p("Silence on this phone", "Silenciar en este celular");
        p("Hear them again", "Volver a escucharlos");
        p("Forget this person", "Olvidar a esta persona");
        p("Remove picture", "Quitar imagen");
        p("Hear them", "Escucharlos");
        p("Silence", "Silenciar");
        p("Their voice and location will come through again.", "Su voz y su ubicación volverán a llegar.");
        p("Only on this phone.", "Solo en este celular.");
        p("You will not hear them or get their location.", "No los oirás ni recibirás su ubicación.");
        r("Hear (.+) again\\?", m -> "¿Volver a escuchar a " + m.group(1) + "?");
        r("Silence (.+)\\?", m -> "¿Silenciar a " + m.group(1) + "?");
        r("Picture for (.+)", m -> "Imagen para " + m.group(1));
        r("Picture (\\d+)", m -> "Imagen " + m.group(1));
        p("laughing", "risa");
        p("thumbs up", "pulgar arriba");
        p("heart", "corazón");
        p("party", "fiesta");
        p("wave", "saludo");
        p("fire", "fuego");
        p("poop", "caca");
        r("Send reaction: (.+)", m -> "Enviar reacción: " + t(m.group(1)));

        // ---- location ----
        p("Send your location?", "¿Enviar tu ubicación?");
        p("Everyone on the channel gets where you are right now, once.",
                "Todos en el canal reciben dónde estás ahora, una sola vez.");
        p("Squawk does not keep following you.", "Squawk no sigue rastreándote.");
        p("Send", "Enviar");
        p("Turn on Location, then try again", "Activa la ubicación y vuelve a intentar");
        p("Could not send your location.", "No se pudo enviar tu ubicación.");
        p("Try again outdoors.", "Intenta otra vez al aire libre.");
        p("Shared locations", "Ubicaciones compartidas");
        p("Drive there in Waze", "Ir allí con Waze");
        p("Open in another maps app", "Abrir en otra app de mapas");
        p("No app on this phone can open that", "Ninguna app de este celular puede abrir eso");
        p("Allow Location for Squawk in your phone's Settings", "Permite la ubicación para Squawk en los Ajustes de tu celular");
        p("Allow the microphone for Squawk in your phone's Settings",
                "Permite el micrófono para Squawk en los Ajustes de tu celular");

        // ---- connecting and checking ----
        r("Fill in: (.+)", m -> "Completa: " + t(m.group(1)));
        r("First enter a password of (\\d+) or more characters",
                m -> "Primero escribe una contraseña de " + m.group(1) + " o más caracteres");
        r("Password too short: use (\\d+) or more characters",
                m -> "Contraseña muy corta: usa " + m.group(1) + " o más caracteres");
        p("Connecting...", "Conectando...");
        p("Connected", "Conectado");
        p("Not connected", "No conectado");
        p("Connection lost, retrying...", "Conexión perdida, reintentando...");
        p("Connection lost: not everything was sent", "Conexión perdida: no todo se envió");
        p("Relay refused the login", "El relé rechazó el usuario");
        p("Relay refused the password", "El relé rechazó la contraseña");
        p("Relay is busy, retrying...", "El relé está ocupado, reintentando...");
        p("No internet, waiting...", "Sin internet, esperando...");
        p("Cannot reach relay, retrying...", "No se puede llegar al relé, reintentando...");
        p("Check the relay address", "Revisa la dirección del relé");
        p("Could not join the channel", "No se pudo entrar al canal");
        r("Error: (.*)", m -> "Error: " + m.group(1));
        p("Microphone unavailable", "Micrófono no disponible");
        p("You are on a phone call", "Estás en una llamada");
        p("Your location was sent", "Tu ubicación fue enviada");
        p("Ignored an old message: check phone clocks", "Mensaje viejo ignorado: revisa los relojes de los celulares");
        p("Listening to your channel", "Escuchando tu canal");
        p("Squawk is on", "Squawk está activo");
        p("Unmute", "Activar sonido");
        p("Listening", "Escuchando");

        // ---- the first-time tip ----
        p("You are on the air", "Estás al aire");
        p("Hold the big button and talk.", "Mantén presionado el botón grande y habla.");
        p("Let go to send.", "Suéltalo para enviar.");
        p("Everyone with the same channel code hears you.", "Todos los que tengan el mismo código de canal te escuchan.");
        p("Invite sends a link that sets up a friend.", "Invitar envía un enlace que configura a un amigo.");
        p("Funny sounds and Send location are below the button.",
                "Sonidos graciosos y Enviar ubicación están debajo del botón.");
        p("Leave disconnects.", "Salir te desconecta.");
        p("If something looks wrong, tap the small status line to send a report.",
                "Si algo se ve mal, toca la línea de estado pequeña para enviar un informe.");
        p("Got it", "Entendido");

        // ---- reports and stopping ----
        p("Send a report?", "¿Enviar un informe?");
        p("It lists the app version, your phone model, the connection status, how many people and messages were seen, and a short log of connection events.",
                "Incluye la versión de la app, el modelo de tu celular, el estado de la conexión, cuántas personas y mensajes se vieron, y un registro corto de eventos de conexión.");
        p("It has no passwords, no voices and no locations.", "No incluye contraseñas, voces ni ubicaciones.");
        p("A screenshot of this screen can be added.", "Se puede agregar una captura de esta pantalla.");
        p("You choose who gets it.", "Tú eliges quién lo recibe.");
        p("With screenshot", "Con captura");
        p("Text only", "Solo texto");
        p("Could not take a screenshot, sending text only", "No se pudo tomar la captura, se envía solo texto");
        p("Send report", "Enviar informe");
        p("Stop listening now?", "¿Dejar de escuchar ahora?");
        p("Squawk is still connected and listening in the background.", "Squawk sigue conectado y escuchando en segundo plano.");
        p("Stop it, or keep it on?", "¿Lo detienes o lo dejas activo?");
        p("Stop listening", "Dejar de escuchar");
        p("Keep it on", "Seguir activo");
        p("Simple mode: just the big talk button", "Modo simple: solo el botón grande para hablar");
        p("Ready. Tap the big button, talk, then tap again.", "Listo. Toca el botón grande, habla y vuelve a tocar.");
        p("Ready. Hold the big button and talk.", "Listo. Mantén el botón grande y habla.");
        p("Muted: tap Mute to hear again", "En silencio: toca Silencio para volver a oír");
        p("More", "Más");
        p("Tap here if you cannot see them.", "Toca aquí si no los ves.");
        p("Cannot see anyone?", "¿No ves a nadie?");
        p("This phone is not getting through to the relay yet. Check the internet, then try Stop and leave and connect again.",
                "Este celular todavía no llega al relé. Revisa el internet, luego prueba Parar y salir y conéctate otra vez.");
        p("Someone is on this code, but their Squawk could not be read. Ask them to install the newest Squawk.",
                "Hay alguien en este código, pero su Squawk no se pudo leer. Pídele que instale el Squawk más nuevo.");
        p("This phone is working. The other person just has to be on the same code.",
                "Este celular funciona. La otra persona solo tiene que estar en el mismo código.");
        p("Your code is", "Tu código es");
        p("Ask them to open Squawk and look at the CODE at the top. It must be the same.",
                "Pídele que abra Squawk y mire el CÓDIGO arriba. Tiene que ser el mismo.");
        p("Both phones need the newest Squawk", "Los dos celulares necesitan el Squawk más nuevo");
        p("Last seen:", "Visto por última vez:");
        p("Simple mode: the whole area around the button talks", "Modo simple: toda la zona alrededor del botón habla");
        p("Connect by itself when I open Squawk", "Conectar solo al abrir Squawk");
        p("Invite a friend", "Invitar a un amigo");
        p("Stop and leave", "Parar y salir");
        p("Turn off Simple mode", "Quitar el modo simple");
        p("Stop listening?", "¿Dejar de escuchar?");
        p("You will not hear anyone until you open Squawk again.", "No oirás a nadie hasta que vuelvas a abrir Squawk.");

        // ---- privacy ----
        p("How Squawk treats your privacy", "Cómo trata Squawk tu privacidad");
        p("Voices, call signs and locations are encrypted on your phone.",
                "Las voces, los nombres de radio y las ubicaciones se cifran en tu celular.");
        p("Only people with the same password can read them.", "Solo quienes tengan la misma contraseña pueden leerlos.");
        p("The relay that passes messages on can see your internet address and when you talk, not what you say or where you are.",
                "El relé que reenvía los mensajes puede ver tu dirección de internet y cuándo hablas, no lo que dices ni dónde estás.");
        p("Your location is sent only when you tap Send location and confirm.",
                "Tu ubicación se envía solo cuando tocas Enviar ubicación y confirmas.");
        p("Nothing is recorded to storage.", "Nada se graba en el almacenamiento.");
        p("Nothing you hear is recorded to storage.", "Nada de lo que oyes se graba en el almacenamiento.");
        p("The only recordings kept are the clips you make yourself in My clips.",
                "Las únicas grabaciones que se guardan son los clips que tú mismo haces en Mis clips.");
        p("The last few messages stay in memory until you leave.", "Los últimos mensajes quedan en la memoria hasta que salgas.");
        p("The call signs you meet, the pictures you give them and the channels you save are kept on this phone only.",
                "Los nombres de radio que conoces, las imágenes que les das y los canales que guardas se quedan solo en este celular.");
        p("Options > Forget the people I have met clears the list.", "Opciones > Olvidar a la gente que conocí borra la lista.");
        p("A report is sent only when you tap Send a report and pick where it goes.",
                "Un informe se envía solo cuando tocas Enviar un informe y eliges a dónde va.");
        p("Anyone with the password can listen, talk and use any name.",
                "Cualquiera con la contraseña puede escuchar, hablar y usar cualquier nombre.");
        p("Share it only with people you trust.", "Compártela solo con personas de confianza.");

        // ---- sounds ----
        p("Air horn", "Corneta de aire");
        p("Sad trombone", "Trombón triste");
        p("Ba-dum-tss", "Ba-dum-tss");
        p("Boing", "Boing");
        p("Laser", "Láser");
        p("Crickets", "Grillos");
        p("Siren", "Sirena");
        p("Ta-da!", "¡Tan-tan!");
        p("Slide whistle", "Silbato deslizante");
        p("Rubber duck", "Patito de goma");
        p("Dial-up modem", "Módem antiguo");
        p("Fart", "Peo");
        p("Long wet fart", "Peo largo y mojado");
        p("Burp", "Eructo");
        p("Bleeped rant", "Insultos censurados");
        p("Squeaky fart", "Peo chillón");
        p("Machine-gun farts", "Peos ametralladora");
        p("Whoopee cushion", "Cojín de peos");
        p("Trumpet fart", "Peo trompeta");
        p("Sneaky silent one", "El silencioso");
        p("Raspberry", "Trompetilla");
        p("Monster burp", "Eructo monstruo");
        p("Toilet flush", "Jalón del inodoro");
    }
}
