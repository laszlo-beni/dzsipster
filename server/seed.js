// Seeds the DB with a sample deck of cards.
// Replace these with whatever tracks you want.
// You can find a track's Spotify URI by right-clicking it in the Spotify
// desktop app → Share → Copy Spotify URI.

import { db, initDb } from './db.js';

initDb();

const sample = [
  { id: 'a7k2p9', spotify_uri: 'spotify:track:7tFiyTwD0nx5a1eklYtX2J', year: 1975, artist: 'Queen',                title: 'Bohemian Rhapsody' },
  { id: 'b3m5q1', spotify_uri: 'spotify:track:7pKfPomDEeI4TPT6EOYjn9', year: 1971, artist: 'John Lennon',          title: 'Imagine' },
  { id: 'c8n4r2', spotify_uri: 'spotify:track:40riOy7x9W7GXjyGp4pjAv', year: 1971, artist: 'Led Zeppelin',         title: 'Stairway to Heaven' },
  { id: 'd2j7s5', spotify_uri: 'spotify:track:1301WleyT98MSxVHPZCA6M', year: 1991, artist: 'Nirvana',              title: 'Smells Like Teen Spirit' },
  { id: 'e5l9t3', spotify_uri: 'spotify:track:5ChkMS8OtdzJeqyybCc9R5', year: 1971, artist: 'Don McLean',           title: 'American Pie' },
  { id: 'f6p4u8', spotify_uri: 'spotify:track:60a0Rd6pjrkxjPbaKzXjfq', year: 1987, artist: 'Guns N\' Roses',       title: 'Sweet Child O\' Mine' },
  { id: 'g9r1v4', spotify_uri: 'spotify:track:4u7EnebtmKWzUH433cf5Qv', year: 1975, artist: 'Bohemian',             title: 'Hotel California' },
  { id: 'h2t6w7', spotify_uri: 'spotify:track:7snQQk1zcKl8gZ92AnueZW', year: 2003, artist: 'OutKast',              title: 'Hey Ya!' },
  { id: 'i4v3x1', spotify_uri: 'spotify:track:1mea3bSkSGXuIRvnydlB5b', year: 2009, artist: 'Lady Gaga',            title: 'Bad Romance' },
  { id: 'j8w5y9', spotify_uri: 'spotify:track:7qiZfU4dY1lWllzX7mPBI3', year: 2017, artist: 'Ed Sheeran',           title: 'Shape of You' },
  { id: 'k1x7z2', spotify_uri: 'spotify:track:6f3Slt0GbA2bPZlz0aIFXN', year: 1982, artist: 'Michael Jackson',      title: 'Thriller' },
  { id: 'l3y8a4', spotify_uri: 'spotify:track:5ya2gsaIhTkAuWYEMB0nw5', year: 1979, artist: 'The Sugarhill Gang',   title: 'Rapper\'s Delight' },
  { id: 'm5z2b6', spotify_uri: 'spotify:track:4iV5W9uYEdYUVa79Axb7Rh', year: 1958, artist: 'Frank Sinatra',        title: 'New York, New York' },
  { id: 'n7a9c3', spotify_uri: 'spotify:track:0WqIKmW4BTrj3eJFmnCKMv', year: 1963, artist: 'The Ronettes',         title: 'Be My Baby' },
  { id: 'o2b4d8', spotify_uri: 'spotify:track:3AJwUDP919kvQ9QcozQPxg', year: 2014, artist: 'Pharrell Williams',    title: 'Happy' },
];

const stmt = db.prepare(
  'INSERT OR REPLACE INTO cards (id, spotify_uri, year, artist, title) VALUES (?, ?, ?, ?, ?)'
);
const tx = db.transaction((cs) => {
  for (const c of cs) stmt.run(c.id, c.spotify_uri, c.year, c.artist, c.title);
});
tx(sample);

console.log(`Seeded ${sample.length} cards.`);
console.log('Card IDs:', sample.map(c => c.id).join(', '));
