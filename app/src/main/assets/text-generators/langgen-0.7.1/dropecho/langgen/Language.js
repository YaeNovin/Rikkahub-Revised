import {Random} from "../../seedyrng/Random.js"
import {StringMap} from "../../haxe/ds/StringMap.js"
import {EsMap} from "../../genes/util/EsMap.js"
import {Register} from "../../genes/Register.js"
import {Rewrite} from "./Rewrite.js"
import {Orthography} from "./Orthography.js"
import {Consts} from "./Consts.js"
import {StringTools} from "../../StringTools.js"

export const Language = Register.global("$hxClasses")["dropecho.langgen.Language"] = 
class Language extends Register.inherits() {
	new(config, seed) {
		if (seed == null) {
			seed = "";
		};
		this.trans_words = new StringMap();
		this.words_ipa = new StringMap();
		this.words = new StringMap();
		this.syllables = new Array();
		this.random = new Random();
		if (seed != null && seed != "") {
			seed = ((seed == null) ? "null" : "" + seed).split(".")[0];
			this.random.setStringSeed(seed);
		};
		var randommin;
		var tmp;
		if (config != null) {
			tmp = config;
		} else {
			var tmp1 = Consts.getRandomConsonantSet(this.random);
			var tmp2 = Consts.getRandomVowelSet(this.random);
			var tmp3 = Consts.getRandomSyllableStructure(this.random);
			var tmp4 = Consts.getRandomPhraseStructure(this.random);
			var tmp5 = Consts.getRandomSibilantSet(this.random);
			var tmp6 = Consts.getRandomLiquidSet(this.random);
			var tmp7 = Consts.getRandomFinalSet(this.random);
			var tmp8 = Consts.getRandomRewriteSet(this.random);
			randommin = this.random.randomInt(1, 2);
			tmp = {"consonants": tmp1, "vowels": tmp2, "syllable_structure": tmp3, "phrase_structure": tmp4, "sibilants": tmp5, "liquids": tmp6, "finals": tmp7, "rewriteset": tmp8, "word_length_min": randommin, "word_length_max": this.random.randomInt(randommin + 1, randommin + this.random.randomInt(1, 4))};
		};
		this.config = tmp;
		this.orthography = new Orthography(null, seed);
		this.rewrite = new Rewrite(this.config);
		this.genitive = this.createWord("of", 1, 1);
		this.definite = this.createWord("the", 1, 1);
	}
	createSyllable() {
		var split = this.config.syllable_structure.split("");
		var _g = [];
		var _g1 = 0;
		var _g2 = split.length;
		while (_g1 < _g2) {
			var x = _g1++;
			if (split[x] == "?") {
				continue;
			};
			if (x < split.length - 1 && split[x + 1] == "?" && this.random.random() > 0.5) {
				continue;
			};
			var syl;
			switch (split[x]) {
				case "C":
					syl = this.random.choice(this.config.consonants);
					break
				case "F":
					syl = this.random.choice(this.config.finals);
					break
				case "L":
					syl = this.random.choice(this.config.liquids);
					break
				case "S":
					syl = this.random.choice(this.config.sibilants);
					break
				case "V":
					syl = this.random.choice(this.config.vowels);
					break
				default:
				syl = "";
				
			};
			_g.push(syl);
		};
		return _g.join("");
	}
	createWord(key, min, max) {
		if (min == null) {
			min = this.config.word_length_min;
		};
		if (max == null) {
			max = this.config.word_length_max;
		};
		if (key != null && this.words.inst.has(key)) {
			return this.words.inst.get(key);
		};
		var _g = [];
		var _g1 = 0;
		var _g2 = this.random.randomInt(min, max);
		while (_g1 < _g2) {
			++_g1;
			_g.push(this.createSyllable());
		};
		var word = _g.join("");
		var orig = word;
		word = this.orthography.spell(this.rewrite.rewrite(word));
		if (key != null && !this.words.inst.has(key)) {
			this.words.inst.set(key, word);
			this.trans_words.inst.set(word, key);
			this.words_ipa.inst.set(word, orig);
		};
		return word;
	}
	createPhrase(key) {
		var subject = (key != null && this.words.inst.has(key)) ? this.words.inst.get(key) : this.createWord();
		var split = this.config.phrase_structure.split("");
		var _g = [];
		var _g1 = 0;
		var _g2 = split.length;
		while (_g1 < _g2) {
			var x = _g1++;
			if (split[x] == "?") {
				continue;
			};
			if (x < split.length - 1 && split[x + 1] == "?" && this.random.random() > 0.5) {
				continue;
			};
			var phrase;
			switch (split[x]) {
				case "D":
					phrase = this.definite;
					break
				case "G":
					phrase = this.genitive;
					break
				case "N":
					var _g2 = [];
					var k = EsMap.adaptIterator(this.words.inst.keys());
					while (k.hasNext()) _g2.push(k.next());
					var _g3 = [];
					var _g4 = 0;
					while (_g4 < _g2.length) {
						var v = _g2[_g4];
						++_g4;
						if (v != "the" && v != "of") {
							_g3.push(v);
						};
					};
					if (_g3.length > 0) {
						var _this = this.words;
						var key = this.random.choice(_g3);
						phrase = _this.inst.get(key);
					} else {
						phrase = this.createWord();
					};
					break
				case "S":
					phrase = subject;
					break
				default:
				phrase = "";
				
			};
			_g.push(phrase);
		};
		return _g.join(" ");
	}
	translate(text) {
		var tokens = StringTools.trim(text).split(" ");
		var _g = new StringMap();
		var _g1 = 0;
		var _g2 = [];
		var _g3 = 0;
		while (_g3 < tokens.length) {
			var v = tokens[_g3];
			++_g3;
			if (v != null && v.length > 0) {
				_g2.push(v);
			};
		};
		while (_g1 < _g2.length) {
			var x = _g2[_g1];
			++_g1;
			_g.inst.set(x, (this.trans_words.inst.has(x)) ? this.trans_words.inst.get(x) : "UNKNOWN");
		};
		return _g;
	}
	static get __name__() {
		return "dropecho.langgen.Language"
	}
	get __class__() {
		return Language
	}
}

