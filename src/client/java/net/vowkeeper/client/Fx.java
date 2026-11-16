package net.vowkeeper.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** 2D particles for the Vowbook: sparkles, confetti, coins, smoke and crumbling items. */
public final class Fx {
	static final class P {
		float x, y, vx, vy, life, max, size, grav, spin;
		int color;
		String item; // draws an item icon instead of a square
		boolean fade = true;
	}

	final List<P> list = new ArrayList<>();
	final Random rnd = new Random();

	public boolean enabled() { return ClientConfig.get().particles; }

	public void clear() { list.clear(); }

	public void sparkle(float x, float y, int n, int color, float speed) {
		if (!enabled()) return;
		for (int i = 0; i < n; i++) {
			P p = new P();
			double a = rnd.nextDouble() * Math.PI * 2;
			float s = speed * (0.4f + rnd.nextFloat());
			p.x = x; p.y = y; p.vx = (float) Math.cos(a) * s; p.vy = (float) Math.sin(a) * s - speed * 0.3f;
			p.life = p.max = 0.6f + rnd.nextFloat() * 0.6f;
			p.size = 1 + rnd.nextInt(2); p.grav = 40; p.color = color;
			list.add(p);
		}
	}

	public void confetti(float x, float y, int n) {
		if (!enabled()) return;
		int[] cols = {0xFFFFD86A, 0xFF6FB0FF, 0xFFC58CFF, 0xFF8FD27A, 0xFFEF7A68};
		for (int i = 0; i < n; i++) {
			P p = new P();
			p.x = x + (rnd.nextFloat() - 0.5f) * 40; p.y = y;
			p.vx = (rnd.nextFloat() - 0.5f) * 160; p.vy = -60 - rnd.nextFloat() * 140;
			p.life = p.max = 1.2f + rnd.nextFloat() * 0.8f;
			p.size = 2; p.grav = 160; p.color = cols[rnd.nextInt(cols.length)];
			list.add(p);
		}
	}

	public void coins(float x, float y, int n) {
		if (!enabled()) return;
		for (int i = 0; i < n; i++) {
			P p = new P();
			p.x = x + (rnd.nextFloat() - 0.5f) * 30; p.y = y;
			p.vx = (rnd.nextFloat() - 0.5f) * 60; p.vy = -40 - rnd.nextFloat() * 50;
			p.life = p.max = 0.7f + rnd.nextFloat() * 0.3f;
			p.size = 8; p.grav = 120; p.item = "minecraft:gold_nugget";
			list.add(p);
		}
	}

	public void smoke(float x, float y, float w, int n) {
		if (!enabled()) return;
		for (int i = 0; i < n; i++) {
			P p = new P();
			p.x = x + rnd.nextFloat() * w; p.y = y + rnd.nextFloat() * 10;
			p.vx = (rnd.nextFloat() - 0.5f) * 10; p.vy = -10 - rnd.nextFloat() * 15;
			p.life = p.max = 1.2f + rnd.nextFloat();
			p.size = 3 + rnd.nextInt(3); p.grav = -5; p.color = 0xFF3A3A3A;
			list.add(p);
		}
	}

	/** an item icon that falls and fades (the Collector taking it) */
	public void crumble(String item, float x, float y) {
		P p = new P();
		p.x = x; p.y = y; p.vx = (rnd.nextFloat() - 0.5f) * 20; p.vy = -20;
		p.life = p.max = 1.4f; p.size = 16; p.grav = 90; p.item = item;
		list.add(p);
		smoke(x, y, 16, 4);
	}

	public void step(float dt) {
		for (int i = list.size() - 1; i >= 0; i--) {
			P p = list.get(i);
			p.life -= dt;
			if (p.life <= 0) { list.remove(i); continue; }
			p.vy += p.grav * dt;
			p.x += p.vx * dt;
			p.y += p.vy * dt;
		}
	}

	public void draw(Gfx g) {
		for (P p : list) {
			float k = p.fade ? Math.max(0, p.life / p.max) : 1;
			if (p.item != null) {
				if (k > 0.15f) g.item(p.item, p.x - p.size / 2, p.y - p.size / 2, p.size * (0.6f + 0.4f * k));
			} else {
				int s = Math.max(1, Math.round(p.size));
				g.rect(Math.round(p.x), Math.round(p.y), s, s, Gfx.alpha(p.color, k));
			}
		}
	}
}
