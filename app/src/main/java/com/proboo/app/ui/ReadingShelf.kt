package com.proboo.app.ui

import java.time.ZonedDateTime

internal data class Reading(val body: String, val author: String, val book: String, val source: String?, val excerpt: Boolean) {
    val display get() = if (excerpt) "“$body”" else body
    val credit get() = when {
        source == null -> "ProBoo"
        excerpt -> author
        else -> "Reflection on $author"
    }
}

internal object ReadingShelf {
    private fun book(author: String, title: String, url: String, excerpt: String?, vararg reflections: String) = buildList {
        if (excerpt != null) add(Reading(excerpt, author, title, url, true))
        for (line in reflections) add(Reading(line, author, title, url, false))
    }

    private val books = listOf(
        book("Marcus Aurelius", "Meditations · V",
            "https://classics.mit.edu/Antoninus/meditations.5.five.html",
            "I am rising to the work of a human being.",
            "When getting up feels hard, name the person your work will help.",
            "Give the first minutes of the morning to a duty you chose."),
        book("James Clear", "Atomic Habits",
            "https://jamesclear.com/atomic-habits",
            "You fall to the level of your systems.",
            "Make the first step small enough to do on your busiest day.",
            "Put tomorrow’s notebook beside your laptop before you shut it."),
        book("Socrates", "Plato · Apology",
            "https://www.gutenberg.org/files/1656/1656-h/1656-h.htm",
            "the unexamined life is not worth living",
            "What did you believe yesterday that you have reason to question today?",
            "Ask a question that might change your mind."),
        book("Naval Ravikant", "The Almanack · Learn to Love to Read",
            "https://www.navalmanack.com/almanack-of-naval-ravikant/learn-to-love-to-read",
            "Read what you love until you love to read.",
            "Start with the chapter you are curious about.",
            "A book you return to willingly can become a daily habit."),
        book("Alexander the Great", "Plutarch · Life of Alexander, reported letter to Aristotle",
            "https://classics.mit.edu/Plutarch/alexandr.html",
            "I had rather excel others in the knowledge of what is excellent, than in the extent of my power and dominion.",
            "Name one skill you would keep practising if nobody saw your progress.",
            "When something seems unmanageable, look for the detail everyone missed.",
            "Before you ask someone to follow, take the first difficult step yourself."),
        book("Robert Cialdini", "Influence · Consistency, author’s guide",
            "https://www.influenceatwork.com/7-principles-of-persuasion/",
            "People like to be consistent with the things they have previously said or done.",
            "Write down the promise in your own words.",
            "Choose a small commitment you can keep before lunch.",
            "Offer help today without attaching a request to it."),
        book("Epictetus", "Enchiridion · 1",
            "https://classics.mit.edu/Epictetus/epicench.html",
            "Some things are in our control and others not.",
            "You can prepare the interview. Leave the hiring decision to the interviewer.",
            "When a plan breaks, list the choices that remain yours.",
            "Give your attention to the part you can practise."),
        book("Chris Voss", "Never Split the Difference · Black Swan negotiation guide",
            "https://info.blackswanltd.com/hubfs/Content/ebook%20-%20Never%20Split%20the%20Difference%20%28Negotiating%20Contracts%29/BlackSwan_Ebook_NegotiatingContracts.pdf#page=16",
            "How am I supposed to do that?",
            "Before agreeing to a deadline, ask what would have to move.",
            "Repeat the key words you heard, then leave room for a reply.",
            "Ask what success would look like to the other person."),
        book("Seneca", "Letters to Lucilius · 1",
            "https://en.wikisource.org/wiki/Moral_letters_to_Lucilius/Letter_1",
            "While we are postponing, life speeds by.",
            "Reclaim a few minutes by deciding in advance when you will stop scrolling.",
            "Which hour of today did you spend exactly as you intended?"),
        book("Robert Greene", "The 48 Laws of Power · 28",
            "https://www.penguinrandomhouse.com/books/330912/the-48-laws-of-power-by-robert-greene/",
            "Enter Action with Boldness",
            "Make the call you have already rehearsed three times.",
            "Choose a concrete step that will give you new information."),
        book("Marcus Aurelius", "Meditations · VII",
            "https://classics.mit.edu/Antoninus/meditations.7.seven.html",
            "Look within. Within is the fountain of good, and it will ever bubble up, if thou wilt ever dig.",
            "Recall a time you stayed calm under pressure. Practise the same response now."),
        book("Benjamin Franklin", "Autobiography · Daily schedule",
            "https://www.gutenberg.org/files/20203/20203-h/20203-h.htm",
            "What good shall I do this day?",
            "Before bed, write down one thing you did that helped somebody.",
            "Plan tomorrow around the most useful thing you could finish."),
        book("Socrates", "Plato · Crito",
            "https://classics.mit.edu/Plato/crito.html",
            "not life, but a good life, is to be chiefly valued",
            "Which choice could you explain honestly to someone you respect?",
            "When everyone agrees, ask what evidence would prove the group wrong."),
        book("Cal Newport", "Resolve to Live a Deep Life · author essay",
            "https://calnewport.com/resolve-to-live-a-deep-life/",
            "A deep life is a good life, if you’re willing to put in the effort.",
            "Book one undisturbed half hour for the hardest part of your project.",
            "Write a question at the top of the page. Work until you can answer it."),
        book("Seneca", "Letters to Lucilius · 13",
            "https://en.wikisource.org/wiki/Moral_letters_to_Lucilius/Letter_13",
            "we suffer more often in imagination than in reality.",
            "Separate the facts of the setback from what you fear will happen next."),
        book("Naval Ravikant", "The Almanack · Long-term games",
            "https://www.navalmanack.com/almanack-of-naval-ravikant/play-long-term-games-with-long-term-people",
            "All the returns in life, whether in wealth, relationships, or knowledge, come from compound interest.",
            "Pick a project whose next lesson builds on the last.",
            "Work with people you hope to know in ten years."),
        book("Marcus Aurelius", "Meditations · X",
            "https://classics.mit.edu/Antoninus/meditations.10.ten.html",
            "No longer talk at all about the kind of man that a good man ought to be, but be such.",
            "Which quality you admire can you put into action in the next five minutes?"),
        book("Robert Greene", "Mastery · Apprenticeship",
            "https://www.penguinrandomhouse.com/books/302099/mastery-by-robert-greene/9780143124177/",
            null,
            "Watch a skilled colleague work. Notice the order in which they check things.",
            "Ask your mentor for one specific correction. Try it before the day ends.",
            "Repeat a difficult exercise slowly enough to see exactly where it goes wrong.",
            "Choose a problem just beyond your current skill and keep a record of each attempt."),
        book("Seneca", "Letters to Lucilius · 7",
            "https://en.wikisource.org/wiki/Moral_letters_to_Lucilius/Letter_7",
            "Welcome those whom you yourself can improve.",
            "Explain today’s lesson to a beginner. Note where your explanation gets vague."),
        book("James Clear", "Atomic Habits · author quotation",
            "https://jamesclear.com/quotes/every-action-you-take-is-a-vote-for-the-type-of-person-you-wish-to-become",
            "Every action you take is a vote for the type of person you wish to become.",
            "What would a reliable teammate do with the next ten minutes?"),
        book("Henry David Thoreau", "Walden · Where I Lived, and What I Lived For",
            "https://www.gutenberg.org/files/205/205-h/205-h.htm",
            "Simplify, simplify.",
            "Take one recurring obligation off the calendar if it no longer serves a purpose.",
            "Try one walk with nothing playing in your ears."),
        book("Marcus Aurelius", "Meditations · IV",
            "https://classics.mit.edu/Antoninus/meditations.4.four.html",
            "For nowhere either with more quiet or more freedom from trouble does a man retire than into his own soul",
            "Try a quiet minute between meetings before you check messages."),
        book("Seneca", "Letters to Lucilius · 20",
            "https://en.wikisource.org/wiki/Moral_letters_to_Lucilius/Letter_20",
            "Prove your words by your deeds.",
            "Fulfil the smallest promise on your list before making another."),
        book("Greg McKeown", "Essentialism",
            "https://gregmckeown.com/books/essentialism/",
            null,
            "If only one task could survive a shorter workday, which would you keep?",
            "Leave space between two commitments so the first can end well.",
            "Before taking on another project, name what you will put down."),
        book("James Allen", "As a Man Thinketh · Thought and Circumstances",
            "https://www.gutenberg.org/files/4507/4507-h/4507-h.htm",
            "Man’s mind may be likened to a garden",
            "Notice the thought you keep rehearsing. Decide whether you want to strengthen it."),
        book("Seneca", "Letters to Lucilius · 2",
            "https://en.wikisource.org/wiki/Moral_letters_to_Lucilius/Letter_2",
            "Everywhere means nowhere.",
            "Stay with a single book long enough to try one of its ideas."),
        book("Simon Sinek", "Start With Why",
            "https://simonsinek.com/books/start-with-why/",
            null,
            "Before opening your slides, write down why this project matters.",
            "Tell your team who benefits when the task is finished."),
        book("Marcus Aurelius", "Meditations · VIII",
            "https://classics.mit.edu/Antoninus/meditations.8.eight.html",
            "If thou art pained by any external thing, it is not this thing that disturbs thee, but thy own judgement about it.",
            "Read the feedback again after the first sting has passed."),
        book("Seneca", "Letters to Lucilius · 76",
            "https://en.wikisource.org/wiki/Moral_letters_to_Lucilius/Letter_76",
            "You should keep learning as long as you are ignorant",
            "Ask the basic question you were too embarrassed to ask yesterday."),
        book("Plato", "Republic · II",
            "https://www.gutenberg.org/files/1497/1497-h/1497-h.htm",
            "the beginning is the most important part of any work",
            "Prepare the first example before trying to teach the whole subject."),
        book("Zeno of Citium", "Diogenes Laertius · Lives VII, 23",
            "https://en.wikisource.org/wiki/Lives_of_the_Eminent_Philosophers/Book_VII",
            "The reason why we have two ears and only one mouth is that we may listen the more and talk the less.",
            "In your next meeting, hear the whole question before planning the answer."),
        book("Cleanthes", "Diogenes Laertius · Lives VII, 168",
            "https://en.wikisource.org/wiki/Lives_of_the_Eminent_Philosophers/Book_VII",
            null,
            "On a busy workday, reserve a small stretch for study. Even ten focused minutes count.",
            "Do one honest piece of practice with whatever tools you already have.")
    )
    val entries: List<Reading> by lazy {
        val library = books.flatten()
        val originals = MotivationPlan.lines.map { Reading(it, "ProBoo", "Daily practice", null, false) }
        val direct = library.filter { it.excerpt }
        val reflections = library.filterNot { it.excerpt }
        buildList {
            for (i in 0 until maxOf(direct.size, originals.size, (reflections.size+1)/2)) {
                direct.getOrNull(i)?.let(::add)
                reflections.getOrNull(i)?.let(::add)
                originals.getOrNull(i)?.let(::add)
                reflections.getOrNull(i + (reflections.size+1)/2)?.let(::add)
            }
        }
    }

    // Local clock boundaries keep the reading consistent through travel and DST.
    fun slot(now: ZonedDateTime): Long = now.toLocalDate().toEpochDay()*2 + when {
        now.hour < 8 -> -1
        now.hour < 20 -> 0
        else -> 1
    }
    fun at(now: ZonedDateTime): Reading = entries[Math.floorMod(slot(now),entries.size.toLong()).toInt()]
    fun next(now: ZonedDateTime): ZonedDateTime {
        val date = if (now.hour >= 20) now.toLocalDate().plusDays(1) else now.toLocalDate()
        return date.atTime(if (now.hour in 8..19) 20 else 8,0).atZone(now.zone)
    }
}
