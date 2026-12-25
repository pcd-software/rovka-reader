/*
 * Rovka Reader
 * Copyright (C) 2026 pcd
 *
 * This program is free software: you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package org.coolreader.crengine;

import android.content.Context;

import java.util.Locale;

/**
 * Rovka Reader: Project Gutenberg's main categories ("bookshelves"), as listed on
 * https://www.gutenberg.org/ebooks/categories. Gutenberg has no OPDS feed that lists them,
 * only one feed per category (/ebooks/bookshelf/ID.opds), so the list is built in.
 */
public final class GutenbergTopics {

	private GutenbergTopics() { }

	public static final class Topic {
		public final int id;
		public final String en, hu;
		Topic(int id, String en, String hu) { this.id = id; this.en = en; this.hu = hu; }
		public String name(boolean hungarian) { return hungarian ? hu : en; }
		public String url() { return "https://www.gutenberg.org/ebooks/bookshelf/" + id + ".opds"; }
	}

	public static final class Group {
		public final String en, hu;
		public final Topic[] topics;
		Group(String en, String hu, Topic... topics) { this.en = en; this.hu = hu; this.topics = topics; }
		public String name(boolean hungarian) { return hungarian ? hu : en; }
	}

	private static Topic t(int id, String en, String hu) { return new Topic(id, en, hu); }

	public static final Group[] GROUPS = {
		new Group("Literature", "Irodalom",
			t(644, "Adventure", "Kaland"),
			t(654, "American Literature", "Amerikai irodalom"),
			t(653, "British Literature", "Brit irodalom"),
			t(652, "French Literature", "Francia irodalom"),
			t(651, "German Literature", "Német irodalom"),
			t(650, "Russian Literature", "Orosz irodalom"),
			t(649, "Classics of Literature", "Klasszikusok"),
			t(643, "Biographies", "Életrajzok"),
			t(645, "Novels", "Regények"),
			t(634, "Short Stories", "Novellák"),
			t(637, "Poetry", "Versek"),
			t(642, "Plays/Films/Dramas", "Színművek, filmek, drámák"),
			t(639, "Romance", "Romantikus"),
			t(638, "Science-Fiction & Fantasy", "Sci-fi és fantasy"),
			t(640, "Crime, Thrillers & Mystery", "Krimi, thriller, rejtély"),
			t(646, "Mythology, Legends & Folklore", "Mitológia, legendák, népmesék"),
			t(641, "Humour", "Humor"),
			t(636, "Children & Young Adult Reading", "Gyerek- és ifjúsági irodalom"),
			t(633, "Literature - Other", "Egyéb irodalom")),
		new Group("Science & Technology", "Tudomány és technika",
			t(671, "Engineering & Technology", "Mérnöki tudomány és technika"),
			t(672, "Mathematics", "Matematika"),
			t(667, "Science - Physics", "Fizika"),
			t(668, "Science - Chemistry/Biochemistry", "Kémia, biokémia"),
			t(669, "Science - Biology", "Biológia"),
			t(670, "Science - Earth/Agricultural/Farming", "Földtudomány, mezőgazdaság"),
			t(673, "Research Methods/Statistics/Information Sys", "Kutatásmódszertan, statisztika, informatika"),
			t(685, "Environmental Issues", "Környezetvédelem")),
		new Group("History", "Történelem",
			t(656, "History - American", "Amerikai történelem"),
			t(657, "History - British", "Brit történelem"),
			t(658, "History - European", "Európai történelem"),
			t(659, "History - Ancient", "Ókor"),
			t(660, "History - Medieval/Middle Ages", "Középkor"),
			t(661, "History - Early Modern (c. 1450-1750)", "Kora újkor (1450–1750)"),
			t(662, "History - Modern (1750+)", "Újkor (1750-től)"),
			t(663, "History - Religious", "Vallástörténet"),
			t(664, "History - Royalty", "Uralkodók, királyi családok"),
			t(665, "History - Warfare", "Hadtörténet"),
			t(666, "History - Schools & Universities", "Iskolák és egyetemek története"),
			t(655, "History - Other", "Egyéb történelem"),
			t(686, "Archaeology & Anthropology", "Régészet és antropológia")),
		new Group("Social Sciences & Society", "Társadalom",
			t(695, "Business/Management", "Üzlet, menedzsment"),
			t(696, "Economics", "Közgazdaságtan"),
			t(689, "Law & Criminology", "Jog és kriminológia"),
			t(690, "Gender & Sexuality Studies", "Társadalmi nemek, szexualitás"),
			t(688, "Psychiatry/Psychology", "Pszichiátria, pszichológia"),
			t(693, "Sociology", "Szociológia"),
			t(694, "Politics", "Politika"),
			t(701, "Parenthood & Family Relations", "Szülők és család"),
			t(700, "Old Age & the Elderly", "Időskor")),
		new Group("Arts & Culture", "Művészet és kultúra",
			t(675, "Art", "Művészet"),
			t(674, "Architecture", "Építészet"),
			t(677, "Music", "Zene"),
			t(676, "Fashion", "Divat"),
			t(698, "Journalism/Media/Writing", "Újságírás, média, írás"),
			t(687, "Language & Communication", "Nyelv és kommunikáció"),
			t(647, "Essays, Letters & Speeches", "Esszék, levelek, beszédek")),
		new Group("Religion & Philosophy", "Vallás és filozófia",
			t(692, "Religion/Spirituality", "Vallás, spiritualitás"),
			t(691, "Philosophy & Ethics", "Filozófia, etika")),
		new Group("Lifestyle & Hobbies", "Életmód és hobbi",
			t(678, "Cooking & Drinking", "Főzés, italok"),
			t(680, "Sports/Hobbies", "Sport, hobbi"),
			t(679, "How To ...", "Hogyan csináljam?"),
			t(648, "Travel Writing", "Útleírások"),
			t(683, "Nature/Gardening/Animals", "Természet, kert, állatok"),
			t(703, "Sexuality & Erotica", "Szexualitás, erotika")),
		new Group("Health & Medicine", "Egészség",
			t(681, "Health & Medicine", "Egészség, orvoslás"),
			t(682, "Drugs/Alcohol/Pharmacology", "Gyógyszerek, alkohol, drogok"),
			t(684, "Nutrition", "Táplálkozás")),
		new Group("Education & Reference", "Oktatás és tudástár",
			t(697, "Encyclopedias/Dictionaries/Reference", "Lexikonok, szótárak"),
			t(704, "Teaching & Education", "Tanítás, oktatás"),
			t(702, "Reports & Conference Proceedings", "Beszámolók, konferenciák"),
			t(699, "Journals", "Folyóiratok")),
	};

	public static int topicCount() {
		int n = 0;
		for (Group g : GROUPS)
			n += g.topics.length;
		return n;
	}

	/** Hungarian names when the app runs in Hungarian, Gutenberg's own English names otherwise. */
	public static boolean hungarian(Context c) {
		Locale l = c.getResources().getConfiguration().locale;
		return l != null && "hu".equals(l.getLanguage());
	}

	public static boolean isGutenberg(String url) {
		return url != null && url.toLowerCase(Locale.ROOT).contains("gutenberg.org");
	}
}
