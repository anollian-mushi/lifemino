package com.anodomino.lifemino.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Every quotation was found word for word in a public-domain text. Never add one from memory. */
data class Quote(val text: String, val source: String) {
    companion object {
        private val start = LocalDate.of(2026, 1, 1)

        /** One for each day. The list is used up before any comes back. */
        fun ofTheDay(list: List<Quote>, day: LocalDate, maximum: Int = Int.MAX_VALUE): Quote {
            val fitting = list.filter { it.text.length <= maximum }
            return fitting[Math.floorMod(ChronoUnit.DAYS.between(start, day), fitting.size.toLong()).toInt()]
        }

        /** From writers and thinkers. */
        val everyday = listOf(
            Quote("Only that day dawns to which we are awake.", "Henry David Thoreau, Walden"),
            Quote("Nothing great was ever achieved without enthusiasm.", "Ralph Waldo Emerson, Circles"),
            Quote("Men are disturbed not by things, but by the views which they take of things.", "Epictetus, Enchiridion"),
            Quote("Those who are happiest are those who do the most for others.", "Booker T. Washington, Up from Slavery"),
            Quote("Our doubts are traitors, and make us lose the good we oft might win by fearing to attempt.", "Shakespeare, Measure for Measure"),
            Quote("Resolve to perform what you ought; perform without fail what you resolve.", "Benjamin Franklin, Autobiography"),
            Quote("Look within; within is the fountain of all good.", "Marcus Aurelius, Meditations"),
            Quote("The only way to have a friend is to be one.", "Ralph Waldo Emerson, Friendship"),
            Quote("To affect the quality of the day, that is the highest of arts.", "Henry David Thoreau, Walden"),
            Quote("The unexamined life is not worth living.", "Socrates, in Plato’s Apology"),
            Quote("How poor are they that have not patience! What wound did ever heal but by degrees?", "Shakespeare, Othello"),
            Quote("There is as much dignity in tilling a field as in writing a poem.", "Booker T. Washington, Up from Slavery"),
            Quote("Trust thyself: every heart vibrates to that iron string.", "Ralph Waldo Emerson, Self-Reliance"),
            Quote("Not I, not any one else can travel that road for you, you must travel it for yourself.", "Walt Whitman, Song of Myself"),
            Quote("Goodness is the only investment that never fails.", "Henry David Thoreau, Walden"),
            Quote("First keep thyself in peace, and then shalt thou be able to be a peacemaker towards others.", "Thomas à Kempis, The Imitation of Christ"),
            Quote("I would permit no man, no matter what his colour might be, to narrow and degrade my soul by making me hate him.", "Booker T. Washington, Up from Slavery"),
            Quote("Things won are done; joy’s soul lies in the doing.", "Shakespeare, Troilus and Cressida"),
            Quote("Things do not change; we change.", "Henry David Thoreau, Walden"),
            Quote("The best kind of revenge is, not to become like unto them.", "Marcus Aurelius, Meditations"),
            Quote("Lose no time; be always employ’d in something useful.", "Benjamin Franklin, Autobiography"),
            Quote("Love all, trust a few, do wrong to none.", "Shakespeare, All’s Well That Ends Well"),
            Quote("Without labour thou drawest not near to rest, nor without fighting comest thou to victory.", "Thomas à Kempis, The Imitation of Christ"),
            Quote("If you have built castles in the air, your work need not be lost; that is where they should be. Now put the foundations under them.", "Henry David Thoreau, Walden"),
            Quote("Nothing can bring you peace but yourself.", "Ralph Waldo Emerson, Self-Reliance"),
            Quote("How far that little candle throws his beams! So shines a good deed in a naughty world.", "Shakespeare, The Merchant of Venice"),
            Quote("There are things which are within our power, and there are things which are beyond our power.", "Epictetus, Enchiridion"),
            Quote("Let all your things have their places; let each part of your business have its time.", "Benjamin Franklin, Autobiography"),
            Quote("However mean your life is, meet it and live it.", "Henry David Thoreau, Walden"),
            Quote("Success is to be measured not so much by the position that one has reached in life as by the obstacles which he has overcome while trying to succeed.", "Booker T. Washington, Up from Slavery"),
        )

        /** Douay-Rheims Bible. Its older Psalm numbers are followed by the usual ones. */
        val scripture = listOf(
            Quote("Be not overcome by evil: but overcome evil by good.", "Romans 12:21"),
            Quote("The Lord ruleth me: and I shall want nothing.", "Psalm 22:1 (23)"),
            Quote("Rejoice in the Lord always: again, I say, rejoice.", "Philippians 4:4"),
            Quote("Thy word is a lamp to my feet, and a light to my paths.", "Psalm 118:105 (119)"),
            Quote("Let all your things be done in charity.", "1 Corinthians 16:14"),
            Quote("Have confidence in the Lord with all thy heart, and lean not upon thy own prudence.", "Proverbs 3:5"),
            Quote("I can do all things in him who strengtheneth me.", "Philippians 4:13"),
            Quote("Blessed are the peacemakers: for they shall be called the children of God.", "Matthew 5:9"),
            Quote("This is the day which the Lord hath made: let us be glad and rejoice therein.", "Psalm 117:24 (118)"),
            Quote("And we know that to them that love God all things work together unto good.", "Romans 8:28"),
            Quote("The Lord is my light and my salvation, whom shall I fear?", "Psalm 26:1 (27)"),
            Quote("Ask, and it shall be given you: seek, and you shall find: knock, and it shall be opened to you.", "Matthew 7:7"),
            Quote("A mild answer breaketh wrath: but a harsh word stirreth up fury.", "Proverbs 15:1"),
            Quote("My grace is sufficient for thee: for power is made perfect in infirmity.", "2 Corinthians 12:9"),
            Quote("Fear not, for I am with thee: turn not aside, for I am thy God.", "Isaiah 41:10"),
            Quote("Pray without ceasing.", "1 Thessalonians 5:17"),
            Quote("Peace I leave with you: my peace I give unto you.", "John 14:27"),
            Quote("But they that hope in the Lord shall renew their strength, they shall take wings as eagles.", "Isaiah 40:31"),
            Quote("And as you would that men should do to you, do you also to them in like manner.", "Luke 6:31"),
            Quote("God is charity: and he that abideth in charity abideth in God, and God in him.", "1 John 4:16"),
            Quote("Be still and see that I am God.", "Psalm 45:11 (46)"),
            Quote("And now there remain faith, hope, and charity, these three: but the greatest of these is charity.", "1 Corinthians 13:13"),
            Quote("Casting all your care upon him, for he hath care of you.", "1 Peter 5:7"),
            Quote("The heavens shew forth the glory of God, and the firmament declareth the work of his hands.", "Psalm 18:2 (19)"),
            Quote("You are the light of the world. A city seated on a mountain cannot be hid.", "Matthew 5:14"),
            Quote("All things have their season, and in their times all things pass under heaven.", "Ecclesiastes 3:1"),
        )
    }
}
