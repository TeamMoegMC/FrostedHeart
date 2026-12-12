/*
 * Copyright (c) 2026 TeamMoeg
 *
 * This file is part of Frosted Heart.
 *
 * Frosted Heart is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * Frosted Heart is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Frosted Heart. If not, see <https://www.gnu.org/licenses/>.
 *
 */

package com.teammoeg.frostedresearch.gui.drawdesk.game;

import net.minecraft.nbt.CompoundTag;

import java.util.*;
import java.util.function.Consumer;

import com.mojang.datafixers.util.Pair;

public class ResearchGame {
	/** The final card every board places at its centre; clicking it after the board is cleared wins the game. */
	public static final CardPos FINAL_CARD = CardPos.valueOf(4, 4);
	Card[][] cards = new Card[9][9];
	int addcur;
	int addmax;
	int lvl = -1;
	boolean finished = false;
	Consumer<ResearchGame> listener;

	public ResearchGame() {
		for (int i = 0; i < 9; i++)
			for (int j = 0; j < 9; j++) {
				cards[i][j] = new Card();
			}
	}

	public ResearchGame(ResearchGame from) {
		this();
		load(from.serialize());

	}

	private void AddSector(Set<CardPos> set, int x1, int x2, int y1, int y2) {
		int dx = x1 > x2 ? -1 : 1;
		int dy = y1 > y2 ? -1 : 1;
		for (int i = x1 + dx; i != x2; i += dx) {
			for (int j = y1 + dy; j != y2; j += dy) {
				if (isPlacable(i, j)) {
					if (!isPlacable(i - dx, j) && !isPlacable(i, j - dy)) {
						set.add(CardPos.valueOf(i, j));
						break;
					}
				}
			}
		}
		for (int i = x1; i != x2; i += dx) {
			if (isPlacable(i, y1)) {
				set.add(CardPos.valueOf(i, y1));
				break;
			}
		}
		for (int j = y1; j != y2; j += dy) {
			if (isPlacable(x1, j)) {
				set.add(CardPos.valueOf(x1, j));
				break;
			}
		}
	}

	public boolean canCombine(CardPos c1, CardPos c2) {
		return canCombine(c1.x, c1.y, c2.x, c2.y);
	}

	public boolean canCombine(int x1, int y1, int x2, int y2) {
		if ((x1 != x2 || y1 != y2) && isTouchable(x1, y1) && isTouchable(x2, y2)) {
			Card c1 = get(x1, y1);
			Card c2 = get(x2, y2);
			return c1.match(c2);
		}
		return false;
	}

	public void clear() {
		for (int i = 0; i < 9; i++)
			for (int j = 0; j < 9; j++)
				cards[i][j].clear();
	}

	/**
	 * Testing shortcut: clears a running board and wins it. The caller decides who may use it.
	 *
	 * @return whether a running game was won
	 */
	public boolean forceWin() {
		if (isEmpty())
			return false;
		for (int i = 0; i < 9; i++)
			for (int j = 0; j < 9; j++)
				cards[i][j].show = false;
		addcur = addmax;
		finished = true;
		return true;
	}

	public void doWinPending() {
		for (int i = 0; i < 9; i++)
			for (int j = 0; j < 9; j++) {
				if (cards[i][j].show)
					return;
			}
		finished = true;

	}

	private List<CardCombo> generateSolution(GenerateInfo gen, Random rnd) {
		List<CardCombo> solution = new ArrayList<>();
		// init parameters
		int numWild = gen.numWild;
		int numElms = gen.numElms;
		int numPairs = gen.numPairs;
		int numAdd = gen.numAdd;
		int totalSimple = numWild + numElms * 4;
		float WCchance = numWild * 1F / totalSimple;
		// Add simple pairs
		for (int i = 0; i < 4; i++)
			for (int j = 0; j < numElms; j++)
				numWild -= pushSimple(solution, i + 1, numWild > 0, WCchance, rnd);
		// System.out.println(cs+":"+cs.pack());
		// add remaining wildcard
		if (numWild > 0)
			for (int i = 0; i < numWild; i++)
				solution.add(CardCombo.simple(0));
		// add pairs
		for (int j = 0; j < numPairs; j++)
			solution.add(CardCombo.pair(0));
		// System.out.println(cs+":"+cs.pack());
		solution.addAll(gen.getExtraCombo(rnd));
		// normal add fin
		Collections.shuffle(solution, rnd);
		// add add but preserver order
		addmax = numAdd + 1;
		addcur = 1;
		int[] inserts = new int[numAdd];
		for (int i = 0; i < numAdd; i++) {
			inserts[i] = rnd.nextInt(solution.size());
			/*
			 * CardStat cs=new CardStat(CardType.ADDING,i); cs.num=1;
			 * stats.put(cs.pack(),cs);
			 */
		}
		Arrays.sort(inserts);

		for (int i = 0; i < inserts.length; i++)
			solution.add(inserts[inserts.length - i - 1], CardCombo.add(i + 1));
		// solution generated
		return solution;
	}

	public Card get(CardPos p) {
		return cards[p.x][p.y];
	}

	public Card get(int x, int y) {
		return cards[x][y];
	}

	public int getLvl() {
		return lvl;
	}

	public void setLvl(int lvl) {
		this.lvl = lvl;
	}

	private void getPlacable(Set<CardPos> ret) {
		AddSector(ret, 4, 9, 3, -1);
		AddSector(ret, 3, -1, 4, -1);
		AddSector(ret, 4, -1, 5, 9);
		AddSector(ret, 5, 9, 4, 9);
	}

	public void init(GenerateInfo gen, Random rnd) {
		initWithSolution(gen, rnd);
	}

	/** Builds a solvable board and returns a legal removal order for debug/verification tools. */
	public List<Pair<CardPos, CardPos>> initWithSolution(GenerateInfo gen, Random rnd) {
		resetState();
		List<CardCombo> sol = generateSolution(gen, rnd);
		for (int attempt = 0; attempt < 64; attempt++) {
			var solution = placeSolution(sol, gen, rnd);
			if (solution != null) return solution;
			if (attempt % 8 == 7) sol = generateSolution(gen, rnd);
		}
		return placeFallback(sol);
	}

	public boolean isEmpty() {
		return finished || lvl == -1;
	}

	private boolean isEmpty(int x, int y) {
		if (x < 0 || x >= 9 || y < 0 || y >= 9)
			return true;
		return cards[x][y].isEmpty();
	}

    /** Whether an unfinished board still has a legal pair or its final-card action. */
    public boolean hasAvailableMove() {
        if (finished) return true;
        if (addcur == addmax && isTouchable(FINAL_CARD) && get(FINAL_CARD).ct == CardType.ADDING && get(FINAL_CARD).card == 8) return true;
        for (int x = 0; x < 9; x++) for (int y = 0; y < 9; y++)
            for (int a = x; a < 9; a++) for (int b = 0; b < 9; b++)
                if (canCombine(x, y, a, b)) return true;
        return false;
    }

	public boolean isFinished() {
		return finished;
	}

	private boolean isPlacable(int x, int y) {
		if (x < 0 || x >= 9 || y < 0 || y >= 9)
			return true;
		return cards[x][y].isPlacable();
	}

	public boolean isTouchable(CardPos c1) {
		return isTouchable(c1.x, c1.y);
	}

	public boolean isTouchable(int x, int y) {
		boolean a, b, c, d, ac, ad, bc, bd;
		a = isEmpty(x + 1, y);
		b = isEmpty(x - 1, y);
		c = isEmpty(x, y + 1);
		d = isEmpty(x, y - 1);
		ac = isEmpty(x + 1, y + 1);
		ad = isEmpty(x + 1, y - 1);
		bc = isEmpty(x - 1, y + 1);
		bd = isEmpty(x - 1, y - 1);
		// return a+b+c+d>=2;
		Card cur = get(x, y);
		return (a && c && ac || a && d && ad || b && c && bc || b && d && bd) && !isEmpty(x, y)
			&& (cur.ct != CardType.ADDING || cur.card == addcur || cur.card == 0
				|| (addmax == addcur && cur.card == 8));
	}

	public void load(CompoundTag data) {
		addcur = data.getInt("cur");
		addmax = data.getInt("max");

		lvl = data.contains("number_count") ? data.getInt("number_count") : GenerateInfo.fromLegacyLevel(data.getInt("lvl"));
		int[] arr = data.getIntArray("cards");
		for (int i = 0; i < 9; i++)
			for (int j = 0; j < 9; j++) {
				cards[i][j].read(arr[i + j * 9]);
			}
		// this.calculateCardNum();
		this.onUpdate();
	}

	public void onUpdate() {
		if (listener != null)
			listener.accept(this);
	}

	private List<Pair<CardPos, CardPos>> placeSolution(List<CardCombo> sol, GenerateInfo gen, Random rnd) {
		clear();
		gen.setUnplacable(cards, rnd);
		Set<CardPos> place = new LinkedHashSet<>();
		List<Pair<CardPos, CardPos>> trueSolution = new ArrayList<>();
		cards[4][4].setType(CardType.ADDING, 8);
		cards[4][4].show = true;
		for (CardCombo cc : sol) {
			place.clear();
			getPlacable(place);
			// System.out.println(place.size());
			if (place.size() < 2) {
				return null;// generate attempt failed
			}
			int r1 = rnd.nextInt(place.size());
			int r2 = rnd.nextInt(place.size() - 1);
			if (r2 >= r1) r2++;
			if (r1 > r2) {// swap
				int tmp = r1;
				r1 = r2;
				r2 = tmp;
			}
			Card c1 = null;
			Card c2 = null;
			CardPos cp1 = null;
			CardPos cp2 = null;
			int i = 0;
			for (CardPos cp : place) {
				if (i == r1) {
					c1 = get(cp);
					cp1 = cp;
				}
				if (i == r2) {
					c2 = get(cp);
					cp2 = cp;
					break;
				} // cause r2 is always greater than r1
				i++;
			}
			// System.out.println(r1+","+r2+""+c1+""+c2);
			if (c1 == null || c2 == null)
				return null;// failed
			if (rnd.nextBoolean())
				cc.place(c1, c2);
			else
				cc.place(c2, c1);
			trueSolution.add(0, Pair.of(cp1, cp2));
		}
		return verifiesSolution(trueSolution) ? List.copyOf(trueSolution) : null;
	}

	/** Bounded fallback: peel opposite exposed corners, then build inward-to-outward. */
	private List<Pair<CardPos, CardPos>> placeFallback(List<CardCombo> sol) {
		clear();
		for (Card[] column : cards)
			for (Card card : column) {
				card.setType(CardType.SIMPLE, 1);
				card.show();
			}
		List<Pair<CardPos, CardPos>> positions = new ArrayList<>();
		for (int pair = 0; pair < 40; pair++) {
			outer: for (int x = 0; x < 9; x++)
				for (int y = 0; y < 9; y++) {
					if (x == 4 && y == 4 || !isTouchable(x, y)) continue;
					CardPos first = CardPos.valueOf(x, y), second = CardPos.valueOf(8 - x, 8 - y);
					positions.add(Pair.of(first, second));
					get(first).show = false;
					get(second).show = false;
					break outer;
				}
		}
		clear();
		get(FINAL_CARD).setType(CardType.ADDING, 8);
		get(FINAL_CARD).show();
		List<Pair<CardPos, CardPos>> solution = new ArrayList<>();
		for (int i = 0; i < sol.size(); i++) {
			var pair = positions.get(positions.size() - 1 - i);
			sol.get(i).place(get(pair.getFirst()), get(pair.getSecond()));
			solution.add(0, pair);
		}
		return List.copyOf(solution);
	}

	private boolean verifiesSolution(List<Pair<CardPos, CardPos>> trueSolution) {
		ResearchGame test = new ResearchGame(this);
		for (Pair<CardPos, CardPos> p : trueSolution) {
			if (!test.tryCombine(p.getFirst(), p.getSecond()))
				return false;
		}
		return test.tryCombine(FINAL_CARD, null) && test.isFinished();
	}

	private int pushSimple(List<CardCombo> combos, int type, boolean shouldAdd, float chance, Random rnd) {
		if (shouldAdd && rnd.nextFloat() > chance) {
			combos.add(CardCombo.simpleW(type));
			combos.add(CardCombo.simpleW(type));
			return 1;
		}
		combos.add(CardCombo.simple(type));
		return 0;
	}

	public void reset() {
		resetState();
		clear();
	}

	private void resetState() {
		addcur = 1;
		lvl = -1;
		finished = false;

	}

	public CompoundTag serialize() {
		CompoundTag cnbt = new CompoundTag();
		cnbt.putInt("cur", addcur);
		cnbt.putInt("max", addmax);
		cnbt.putInt("number_count", lvl);
		int[] arr = new int[81];
		for (int i = 0; i < 9; i++)
			for (int j = 0; j < 9; j++) {
				arr[i + j * 9] = cards[i][j].serialize();
			}
		cnbt.putIntArray("cards", arr);
		return cnbt;
	}

	public boolean tryCombine(CardPos c1, CardPos c2) {
		if (c2 == null) {
			if (addcur == addmax && isTouchable(c1)) {
				Card c = get(c1);
				if (c.ct == CardType.ADDING && c.card == 8) {
					c.show = false;
					doWinPending();
					return true;
				}
			}
		} else {
			if (canCombine(c1, c2)) {
				Card cc1 = get(c1);
				Card cc2 = get(c2);
				if (cc1.ct == CardType.ADDING) {
					addcur++;
				}
				cc1.show = false;
				cc2.show = false;
				doWinPending();
				return true;
			}
		}
		return false;
	}

}
