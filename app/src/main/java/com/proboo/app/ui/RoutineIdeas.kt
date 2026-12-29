package com.proboo.app.ui

import com.proboo.app.tasks.Plan
import com.proboo.app.tasks.ReminderEntity
import com.proboo.app.tasks.TaskOccurrenceEntity
import java.time.DayOfWeek
import java.time.ZonedDateTime

/** Stable IDs 1–150 are daily ideas, 151–170 are prompts, 171–185 are priorities. */
internal data class RoutineIdea(
    val id: Int, val name: String, val description: String, val minute: Int
) {
    val period get() = when {
        minute < 720 -> "Morning"
        minute < 1080 -> "Anytime"
        else -> "Evening"
    }
    val category get() = when (id) {
        in 11..20, 171, 172, 173 -> "Health"
        in 21..30, 176 -> "Study"
        93, 177 -> "Coding"
        in 91..96, 99, 100 -> "Work"
        else -> "Personal"
    }

    fun task(workday: Boolean, now: ZonedDateTime = ZonedDateTime.now()): Plan {
        val weekdays = workday && minute in 600 until 1020
        var date = now.toLocalDate()
        val time = java.time.LocalTime.of(minute / 60, minute % 60)
        var start = date.atTime(time).atZone(now.zone)
        while (!start.isAfter(now) || weekdays && date.dayOfWeek in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)) {
            date = date.plusDays(1)
            start = date.atTime(time).atZone(now.zone)
        }
        val at = start.toInstant().toEpochMilli()
        val task = TaskOccurrenceEntity(title = name, description = description, category = category,
            start = at, due = at, zone = now.zone.id, cycle = if (weekdays) "Weekdays" else "Once")
        return Plan(task, reminder = ReminderEntity(0L, at))
    }
}

internal object RoutineIdeas {
    val groups = listOf(
        "Morning Routine and Self-Discipline",
        "Physical Health and Energy",
        "Intelligence and Brain Development",
        "Metacognition and Critical Thinking",
        "Observation and Patrick Jane-Inspired Skills",
        "Communication and Social Intelligence",
        "Emotional Intelligence and Mental Strength",
        "Personality and Character Development",
        "Self-Respect, Confidence and Independence",
        "Productivity, Career and Financial Development",
        "Digital Discipline",
        "Strategic Thinking and Decision-Making",
        "Mature and Respectful Behaviour",
        "Independence and Practical Life Skills",
        "Night Routine and Daily Self-Reflection"
    )
    val all = listOf(
        RoutineIdea(1, "Wake up at a consistent time", "Open the curtains and get out of bed at the time you chose.", 450),
        RoutineIdea(2, "Make your bed immediately", "Straighten the sheets and pillows before leaving the room.", 455),
        RoutineIdea(3, "Avoid your phone for the first 30 minutes", "Leave your phone on its charger until the first half hour is over.", 451),
        RoutineIdea(4, "Drink water after waking up", "Pour a glass of water before reaching for your first coffee or tea.", 460),
        RoutineIdea(5, "Get natural morning sunlight", "Step outside for a few minutes or take a short morning walk.", 470),
        RoutineIdea(6, "Practise meditation or silent reflection", "Sit quietly and follow your breath for five minutes.", 490),
        RoutineIdea(7, "Exercise or stretch your body", "Pick a short walk, gentle stretches or a workout you enjoy.", 480),
        RoutineIdea(8, "Maintain personal hygiene and grooming", "Get ready for the day, even if you are working from home.", 510),
        RoutineIdea(9, "Write down your three most important tasks", "List three outcomes for today and circle the one to start first.", 585),
        RoutineIdea(10, "Complete one meaningful task before entertainment", "Finish a small piece of important work before opening entertainment apps.", 540),
        RoutineIdea(11, "Walk regularly throughout the day", "Take a short walk between work blocks or while on an audio call.", 915),
        RoutineIdea(12, "Eat nutritious and balanced meals", "Step away from your desk and make time for a balanced lunch.", 780),
        RoutineIdea(13, "Include fruits and vegetables in your diet", "Add a piece of fruit to breakfast or vegetables to lunch.", 515),
        RoutineIdea(14, "Stay hydrated", "Refill your water bottle and keep it within reach.", 690),
        RoutineIdea(15, "Maintain comfortable, upright posture", "Adjust your chair and screen so you can work comfortably.", 600),
        RoutineIdea(16, "Limit junk food and excessive sugar", "Choose a snack ahead of time instead of reaching for the nearest packet.", 960),
        RoutineIdea(17, "Take movement breaks during prolonged sitting", "Stand up, stretch and walk away from the desk for a few minutes.", 660),
        RoutineIdea(18, "Practise slow and controlled breathing", "Take a quiet minute to slow your breathing at a comfortable pace.", 930),
        RoutineIdea(19, "Spend some time outdoors", "Close your work tabs and spend a little time outside.", 1020),
        RoutineIdea(20, "Get sufficient quality sleep", "Finish the day in a quiet room and give yourself time to settle.", 1350),
        RoutineIdea(21, "Read at least 10 pages of a good book", "Bookmark your starting page and jot down one idea after ten pages.", 1270),
        RoutineIdea(22, "Learn one new concept", "Pick one unfamiliar topic, study an example and explain it in two sentences.", 675),
        RoutineIdea(23, "Learn and use one unfamiliar word", "Look up one unfamiliar word and use it in a sentence of your own.", 735),
        RoutineIdea(24, "Solve a logical or mathematical problem", "Try one puzzle on paper and check the reasoning behind your answer.", 870),
        RoutineIdea(25, "Practise mental calculations", "Estimate a total or percentage before using a calculator to check it.", 550),
        RoutineIdea(26, "Summarise what you learn in your own words", "Close the lesson and write three sentences from memory.", 990),
        RoutineIdea(27, "Practise active recall", "Turn today's topic into three questions and answer without notes.", 960),
        RoutineIdea(28, "Revise previously learned information", "Revisit yesterday's notes and correct anything you misunderstood.", 615),
        RoutineIdea(29, "Explain a concept as if teaching a beginner", "Teach one idea aloud with an everyday example.", 975),
        RoutineIdea(30, "Practise remembering names, details and information", "Recall three details from today and check them against your notes.", 1050),
        RoutineIdea(31, "Observe your own thoughts", "Notice one thought and describe it without trying to change it.", 500),
        RoutineIdea(32, "Question your assumptions", "List one assumption behind today's plan and how to check it.", 645),
        RoutineIdea(33, "Separate facts from opinions", "Mark what you observed directly and what you inferred.", 720),
        RoutineIdea(34, "Consider opposing viewpoints", "Write the strongest reasonable case for a different answer.", 900),
        RoutineIdea(35, "Think about second-order consequences", "Think through what could happen after the first result.", 840),
        RoutineIdea(36, "Identify your cognitive biases", "Look for one piece of evidence that goes against your first impression.", 945),
        RoutineIdea(37, "Ask yourself why you believe something", "Choose one belief and trace where you picked it up.", 1050),
        RoutineIdea(38, "Form hypotheses and test them", "Predict the result of a small experiment, then compare it with what happened.", 690),
        RoutineIdea(39, "Analyse your mistakes without excessive self-criticism", "Describe what happened and choose one adjustment for the next attempt.", 1000),
        RoutineIdea(40, "Change your opinion when better evidence appears", "Record one idea you revised and the evidence that changed your mind.", 1080),
        RoutineIdea(41, "Notice five details about your surroundings", "Look around and name five things you usually overlook.", 475),
        RoutineIdea(42, "Observe changes in people's usual behaviour", "Notice a change in a familiar routine without assuming a reason.", 705),
        RoutineIdea(43, "Pay attention to speech patterns and word choices", "Listen for the words someone uses to describe their priorities.", 840),
        RoutineIdea(44, "Notice tone, pauses and hesitation", "Notice when a speaker pauses and give them time to finish.", 930),
        RoutineIdea(45, "Observe facial expressions and gestures in context", "Consider the setting and ask before drawing a conclusion from a gesture.", 960),
        RoutineIdea(46, "Notice what people repeatedly emphasise or avoid", "Note a recurring topic and ask whether it deserves more attention.", 990),
        RoutineIdea(47, "Identify recurring behavioural patterns", "Write down one repeated behaviour and the situations where it occurs.", 1080),
        RoutineIdea(48, "Consider multiple explanations for every clue", "Think of two different reasons for the same observation.", 1005),
        RoutineIdea(49, "Verify your observations through respectful questions", "Check your understanding with a neutral question.", 660),
        RoutineIdea(50, "Practise curiosity without judging people prematurely", "Replace a quick judgement with something you could ask respectfully.", 1095),
        RoutineIdea(51, "Listen without interrupting", "Let the speaker finish, then summarise what you heard.", 630),
        RoutineIdea(52, "Speak clearly, calmly and confidently", "Slow down and express the most important point in one sentence.", 600),
        RoutineIdea(53, "Think before speaking", "Pause briefly to choose the words you want to use.", 690),
        RoutineIdea(54, "Maintain natural eye contact", "Give your conversation partner attention in a way that feels comfortable.", 720),
        RoutineIdea(55, "Ask meaningful, open-ended questions", "Ask what helped, what was difficult or what they would try next.", 870),
        RoutineIdea(56, "Give genuine and specific compliments", "Tell someone exactly what they did that helped you.", 970),
        RoutineIdea(57, "Remember people's names and important details", "Recall a person's name and a detail they chose to share.", 1035),
        RoutineIdea(58, "Avoid unnecessary arguments and gossip", "Change the subject or step away from a conversation that feels unhelpful.", 900),
        RoutineIdea(59, "Practise explaining complicated things simply", "Replace technical language with one concrete example.", 950),
        RoutineIdea(60, "Make people feel heard, respected and understood", "Reflect back the main point and ask whether you understood correctly.", 1020),
        RoutineIdea(61, "Pause before reacting emotionally", "Take a breath before answering a difficult message.", 540),
        RoutineIdea(62, "Identify and name your emotions", "Name what you are feeling and what you need right now.", 765),
        RoutineIdea(63, "Accept things outside your control", "Separate what you can influence from what you can let go.", 1080),
        RoutineIdea(64, "Practise patience during frustrating situations", "While waiting, choose one useful or calming thing to do.", 870),
        RoutineIdea(65, "Stop seeking constant external validation", "Evaluate today's work against your own goal before asking for feedback.", 1005),
        RoutineIdea(66, "Avoid taking everything personally", "Think of another explanation for a comment that bothered you.", 1050),
        RoutineIdea(67, "Learn to sit comfortably in silence", "Take a few minutes without music, messages or a screen.", 1230),
        RoutineIdea(68, "Practise gratitude for three things", "Write down three specific moments you appreciated today.", 1290),
        RoutineIdea(69, "Forgive yourself and learn from setbacks", "Describe a setback with the kindness you would offer a friend.", 1300),
        RoutineIdea(70, "Let go of unnecessary resentment", "Decide whether to address an issue, set a boundary or move on.", 1310),
        RoutineIdea(71, "Keep your promises", "Check commitments due today and make time to follow through.", 570),
        RoutineIdea(72, "Speak honestly", "Describe what you know accurately and flag anything uncertain.", 690),
        RoutineIdea(73, "Take responsibility for your mistakes", "Acknowledge one mistake and propose a way to put it right.", 990),
        RoutineIdea(74, "Be punctual", "Open your agenda and join your first session on time.", 595),
        RoutineIdea(75, "Respect everyone regardless of their status", "Give the same attention and courtesy to each person you meet.", 810),
        RoutineIdea(76, "Admit when you do not know something", "Say what you still need to find out and when you will check.", 675),
        RoutineIdea(77, "Maintain humility when you succeed", "Recognise a person or resource that helped you succeed.", 1020),
        RoutineIdea(78, "Show courage when facing uncomfortable situations", "Take the first small step on a task you have been putting off.", 605),
        RoutineIdea(79, "Do the right thing even when nobody is watching", "Check one piece of work as carefully as if a teammate would use it.", 945),
        RoutineIdea(80, "Help someone without expecting anything in return", "Offer practical help with one small task without expecting a favour.", 1050),
        RoutineIdea(81, "Say no when necessary without excessive guilt", "Decline one request you cannot reasonably fit into your day.", 570),
        RoutineIdea(82, "Maintain healthy personal boundaries", "Communicate your working hours and set an end to the workday.", 1020),
        RoutineIdea(83, "Avoid overexplaining every decision", "State a decision and the main reason in a short sentence.", 885),
        RoutineIdea(84, "Spend meaningful time alone", "Choose an activity you enjoy doing on your own.", 1110),
        RoutineIdea(85, "Make your own decisions thoughtfully", "Compare two options against the outcome that matters to you.", 840),
        RoutineIdea(86, "Avoid comparing your progress with others", "Compare today's progress with your own starting point.", 1280),
        RoutineIdea(87, "Accept constructive criticism gracefully", "Ask for an example and decide what to try next.", 990),
        RoutineIdea(88, "Express disagreement respectfully", "Acknowledge the other view before explaining where yours differs.", 720),
        RoutineIdea(89, "Take care of your appearance and clothing", "Choose clothes that feel comfortable and appropriate for your day.", 525),
        RoutineIdea(90, "Walk away from unnecessary disrespect and conflict", "Leave a hostile exchange and decide later whether to revisit it.", 1170),
        RoutineIdea(91, "Complete your highest-priority task first", "Start the most important internship assignment before checking smaller tasks.", 600),
        RoutineIdea(92, "Practise a professional skill for at least 30 minutes", "Spend the first half hour practising one skill for your current role.", 600),
        RoutineIdea(93, "Write code or solve a programming problem", "Implement one small change, test it and note what you learned.", 840),
        RoutineIdea(94, "Improve your English speaking and writing", "Write a short work update in English and practise saying it aloud.", 900),
        RoutineIdea(95, "Work on a personal project or portfolio", "Finish one small portfolio improvement and save an example of the result.", 1110),
        RoutineIdea(96, "Practise focused, distraction-free work", "Pick a single learning goal, silence distractions and work on it until the break.", 630),
        RoutineIdea(97, "Track your daily expenses", "Record today's spending by category and check the total.", 1230),
        RoutineIdea(98, "Avoid impulsive purchases", "Add a nonessential purchase to a list and revisit it later.", 1080),
        RoutineIdea(99, "Review your daily progress", "Record what you finished, any blockers and the first step for tomorrow.", 1005),
        RoutineIdea(100, "Prepare tomorrow's priorities before sleeping", "List tomorrow's top three tasks, set out your materials and check your calendar.", 1305),
        RoutineIdea(101, "Disable unnecessary notifications", "Mute one channel that regularly interrupts your work.", 580),
        RoutineIdea(102, "Avoid mindless scrolling", "Decide what you are opening the app for and when to close it.", 775),
        RoutineIdea(103, "Set limits on social media applications", "Pick one distracting app in App limits and give it a realistic allowance.", 575),
        RoutineIdea(104, "Keep your phone away while studying", "Leave your phone out of reach before the first study session.", 595),
        RoutineIdea(105, "Avoid using your phone during conversations", "Put the phone away and give the person speaking your full attention.", 780),
        RoutineIdea(106, "Avoid scrolling while eating", "Sit down for a screen-free lunch away from your desk.", 780),
        RoutineIdea(107, "Unfollow accounts that consistently waste your time", "Review your feed and mute a source that rarely adds anything to your day.", 1080),
        RoutineIdea(108, "Practise consuming educational content intentionally", "Choose a lesson in advance and take one note before closing it.", 1140),
        RoutineIdea(109, "Spend some time without digital stimulation", "Spend a few minutes walking, drawing or sitting without your phone.", 1050),
        RoutineIdea(110, "Avoid screens for at least 30 minutes before bedtime", "Put devices on charge and spend the next half hour winding down offline.", 1320),
        RoutineIdea(111, "Think several steps ahead", "Outline the next three steps and what each depends on.", 580),
        RoutineIdea(112, "Identify incentives behind decisions", "List what each person involved would like to achieve.", 660),
        RoutineIdea(113, "Consider opportunity costs", "Write down what you would give up by choosing this option.", 750),
        RoutineIdea(114, "Practise first-principles thinking", "Start with what must be true and build the solution from there.", 630),
        RoutineIdea(115, "Practise systems thinking", "Sketch how one change affects the rest of your project.", 860),
        RoutineIdea(116, "Prepare alternatives for important decisions", "Pick a backup plan in case your first approach falls through.", 915),
        RoutineIdea(117, "Identify potential risks before acting", "Identify one likely obstacle and a practical way to handle it.", 600),
        RoutineIdea(118, "Consider long-term consequences", "Compare how the decision might look next week and next year.", 960),
        RoutineIdea(119, "Learn when to cooperate and when to compete", "Decide whether sharing resources or working separately would help more.", 930),
        RoutineIdea(120, "Evaluate decisions based on available evidence", "Compare the options against the facts available when you made the choice.", 1005),
        RoutineIdea(121, "Avoid interrupting someone who is speaking", "Wait for a natural pause before adding your thought.", 615),
        RoutineIdea(122, "Never humiliate someone for entertainment", "Choose humour that everyone involved can enjoy.", 780),
        RoutineIdea(123, "Respect other people's privacy", "Ask before looking at, sharing or discussing someone else's information.", 690),
        RoutineIdea(124, "Keep confidential information private", "Check recipients and remove any private details before sharing a work update.", 1010),
        RoutineIdea(125, "Apologise sincerely when you are wrong", "Acknowledge what happened, its impact and how you will repair it.", 1140),
        RoutineIdea(126, "Give credit where it belongs", "Mention the contribution of someone who helped with your work.", 990),
        RoutineIdea(127, "Celebrate other people's achievements", "Congratulate someone on a specific piece of progress.", 1050),
        RoutineIdea(128, "Avoid complaining without considering solutions", "Pair one concern with a possible solution or a clear request.", 945),
        RoutineIdea(129, "Control your tone during disagreements", "Slow down and lower your voice if the discussion gets tense.", 870),
        RoutineIdea(130, "Treat service workers and strangers respectfully", "Offer a greeting and a thank-you during an everyday interaction.", 1080),
        RoutineIdea(131, "Keep your room and workspace organised", "Clear the desk and leave out only what you need for the first session.", 570),
        RoutineIdea(132, "Clean up after yourself", "Clear your lunch dishes and reset your space before returning to work.", 810),
        RoutineIdea(133, "Learn basic cooking", "Practise one small kitchen skill while preparing a meal.", 1110),
        RoutineIdea(134, "Participate in household responsibilities", "Choose a shared chore and complete it without waiting for a reminder.", 1140),
        RoutineIdea(135, "Organise your important documents", "File one document where you will be able to find it again.", 1065),
        RoutineIdea(136, "Maintain your personal belongings", "Check a frequently used item and clean, charge or repair it as needed.", 1080),
        RoutineIdea(137, "Manage your time independently", "Put study sessions, breaks and an end time on your calendar.", 585),
        RoutineIdea(138, "Learn something about personal finance", "Learn one money concept and make up a simple example.", 1230),
        RoutineIdea(139, "Practise solving everyday problems independently", "Try a safe first step and write down the result before asking for advice.", 720),
        RoutineIdea(140, "Ask for help when genuinely necessary", "Explain the goal, what you tried and the specific help you need.", 930),
        RoutineIdea(141, "Review what you accomplished today", "Write down what you finished, including small things that were easy to miss.", 1260),
        RoutineIdea(142, "Write down one mistake and its lesson", "Describe one mistake and what you want to do differently.", 1265),
        RoutineIdea(143, "Record one interesting observation", "Describe a detail you noticed today and why it caught your attention.", 1270),
        RoutineIdea(144, "Write down one new thing you learned", "Write one sentence about today's topic and an example of how to use it.", 1275),
        RoutineIdea(145, "Reflect on how you treated others", "Recall a conversation and one way you could be more considerate.", 1280),
        RoutineIdea(146, "Identify what distracted you", "Note when you lost focus and one thing to change tomorrow.", 1285),
        RoutineIdea(147, "Prepare your clothes and belongings for tomorrow", "Prepare your clothes, charger and anything needed for the first session.", 1310),
        RoutineIdea(148, "Write down unresolved worries and possible next steps", "Write each worry down with one small next step or a time to revisit it.", 1295),
        RoutineIdea(149, "Appreciate your progress", "Give yourself credit for something that took effort today.", 1300),
        RoutineIdea(150, "Sleep at a consistent time", "Finish the bedtime routine and settle in at your chosen hour.", 1350),
        RoutineIdea(151, "What is the most important thing I should accomplish today?", "Choose one concrete outcome that would make today worthwhile.", 580),
        RoutineIdea(152, "What is within my control?", "Write one action you can take with what is available now.", 510),
        RoutineIdea(153, "What am I unnecessarily worrying about?", "Name the worry and check whether you need to act on it today.", 1260),
        RoutineIdea(154, "What am I avoiding because of fear?", "Pick the smallest manageable step toward something you have avoided.", 590),
        RoutineIdea(155, "What assumption am I making?", "Write one untested belief behind the plan you are about to start.", 600),
        RoutineIdea(156, "What evidence supports my thinking?", "Note the strongest supporting example and its source.", 680),
        RoutineIdea(157, "What could I be wrong about?", "Imagine a result that would make you reconsider.", 700),
        RoutineIdea(158, "What am I missing?", "Identify one missing detail and who might know it.", 720),
        RoutineIdea(159, "What would a wiser version of me do?", "Write the advice you would offer yourself a year from now.", 855),
        RoutineIdea(160, "Am I responding thoughtfully or reacting impulsively?", "Recall a recent response and what a pause might have changed.", 900),
        RoutineIdea(161, "What can I learn from this person?", "Notice one skill or perspective worth learning from a colleague.", 945),
        RoutineIdea(162, "Why am I feeling this emotion?", "Put the feeling into words and note what happened just before it.", 1050),
        RoutineIdea(163, "What is triggering my bad habits?", "Notice a time, place or feeling that tends to precede a distracting habit.", 1110),
        RoutineIdea(164, "What is the long-term consequence of this decision?", "Describe where this choice could lead if repeated for a year.", 1185),
        RoutineIdea(165, "Am I seeking unnecessary validation?", "Think of one decision you would stand by without praise.", 1230),
        RoutineIdea(166, "Did my actions match my values today?", "Match one choice you made today to something you care about.", 1260),
        RoutineIdea(167, "Did I maintain my self-respect while respecting others?", "Recall a moment when you expressed a boundary with kindness.", 1265),
        RoutineIdea(168, "What did I improve today?", "Record one small improvement and what helped you make it.", 1270),
        RoutineIdea(169, "What should I do differently tomorrow?", "Pick one adjustment you can put on tomorrow's schedule.", 1300),
        RoutineIdea(170, "Am I becoming the person I want to be?", "Name one action today that moved you toward the person you want to become.", 1310),
        RoutineIdea(171, "Consistent sleep and wake-up schedule", "Pick a wake-up time and a bedtime that you can keep consistently.", 450),
        RoutineIdea(172, "Physical exercise", "Make time for a form of movement you enjoy before work.", 480),
        RoutineIdea(173, "Healthy eating and hydration", "Step away for a meal, refill your water and take a real break.", 780),
        RoutineIdea(174, "Meditation and stillness", "Spend five quiet minutes noticing your breathing.", 495),
        RoutineIdea(175, "Reading", "Choose a few pages and note one idea worth remembering.", 1260),
        RoutineIdea(176, "Focused studying", "Start a study block with one question to answer and close unrelated tabs.", 600),
        RoutineIdea(177, "Coding and career development", "Build a small example of a skill you want to use in your career.", 840),
        RoutineIdea(178, "Phone usage control", "Put the phone aside and check the limits for your biggest distractions.", 595),
        RoutineIdea(179, "Observation and pattern recognition", "Note a pattern from today and another way to explain it.", 1020),
        RoutineIdea(180, "Metacognition and critical thinking", "Ask which strategy helped you learn and where your reasoning was weak.", 975),
        RoutineIdea(181, "Emotional regulation", "Name a strong feeling and choose how you want to respond.", 1065),
        RoutineIdea(182, "Active listening", "Summarise another person's point before offering your own.", 690),
        RoutineIdea(183, "Honesty and accountability", "Give an honest work update and take ownership of your next step.", 1005),
        RoutineIdea(184, "Gratitude and kindness", "Thank someone for a specific effort and offer one small kindness.", 1200),
        RoutineIdea(185, "Journalling and daily reflection", "Write about a win, a lesson and one thing you want to improve tomorrow.", 1290)
    )
    val habits = all.take(150)
    val questions = all.subList(150, 170)
    val priorities = all.drop(170)
    val workday = listOf(1, 4, 7, 9, 92, 96, 17, 22, 12, 93, 11, 27, 99, 19, 185, 100, 110, 150).map { all[it - 1] }
    fun matching(text: String, section: Int, group: Int): List<RoutineIdea> {
        val needle = text.trim()
        val base = when {
            needle.isNotEmpty() -> all
            section == 0 -> workday
            section == 1 && group in groups.indices -> habits.subList(group * 10, group * 10 + 10)
            section == 1 -> habits
            section == 2 -> priorities
            else -> questions
        }
        return if (needle.isEmpty()) base else base.filter {
            it.name.contains(needle, true) || it.description.contains(needle, true) ||
                it.id.toString() == needle
        }
    }
}
