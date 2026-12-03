import {StringMap} from "../../haxe/ds/StringMap.js"
import {EsMap} from "../../genes/util/EsMap.js"
import {Register} from "../../genes/Register.js"

export const Consts = Register.global("$hxClasses")["dropecho.langgen.Consts"] = 
class Consts {
	static getRandomCorthSet(random) {
		var this1 = Consts.corthsets;
		var _g = [];
		var k = EsMap.adaptIterator(Consts.corthsets.inst.keys());
		while (k.hasNext()) _g.push(k.next());
		var key = random.choice(_g);
		return this1.inst.get(key);
	}
	static getRandomVorthSet(random) {
		var this1 = Consts.vorthsets;
		var _g = [];
		var k = EsMap.adaptIterator(Consts.vorthsets.inst.keys());
		while (k.hasNext()) _g.push(k.next());
		var key = random.choice(_g);
		return this1.inst.get(key);
	}
	static getRandomConsonantSet(random) {
		var _g = [];
		var x = EsMap.adaptIterator(Consts.consonant_sets.inst.keys());
		while (x.hasNext()) _g.push(x.next());
		var this1 = Consts.consonant_sets;
		var key = random.choice(_g);
		return this1.inst.get(key);
	}
	static getRandomVowelSet(random) {
		var _g = [];
		var x = EsMap.adaptIterator(Consts.vowel_sets.inst.keys());
		while (x.hasNext()) _g.push(x.next());
		var this1 = Consts.vowel_sets;
		var key = random.choice(_g);
		return this1.inst.get(key);
	}
	static getRandomSibilantSet(random) {
		var _g = [];
		var x = EsMap.adaptIterator(Consts.sibilant_sets.inst.keys());
		while (x.hasNext()) _g.push(x.next());
		var this1 = Consts.sibilant_sets;
		var key = random.choice(_g);
		return this1.inst.get(key);
	}
	static getRandomFinalSet(random) {
		var _g = [];
		var x = EsMap.adaptIterator(Consts.final_sets.inst.keys());
		while (x.hasNext()) _g.push(x.next());
		var this1 = Consts.final_sets;
		var key = random.choice(_g);
		return this1.inst.get(key);
	}
	static getRandomLiquidSet(random) {
		var _g = [];
		var x = EsMap.adaptIterator(Consts.liquid_sets.inst.keys());
		while (x.hasNext()) _g.push(x.next());
		var this1 = Consts.liquid_sets;
		var key = random.choice(_g);
		return this1.inst.get(key);
	}
	static getRandomRewriteSet(random) {
		var _g = [];
		var x = EsMap.adaptIterator(Consts.rewritesets.inst.keys());
		while (x.hasNext()) _g.push(x.next());
		var this1 = Consts.rewritesets;
		var key = random.choice(_g);
		return this1.inst.get(key);
	}
	static getRandomSyllableStructure(random) {
		return random.choice(Consts.syllable_structures);
	}
	static getRandomPhraseStructure(random) {
		return random.choice(Consts.phrase_structures);
	}
	static get __name__() {
		return "dropecho.langgen.Consts"
	}
	get __class__() {
		return Consts
	}
}


Consts.consonant_sets = (function($this) {var $r0
	var _g = new StringMap();
	_g.inst.set("Minimal", "ptkmnls".split(""));
	_g.inst.set("English-ish", "ptkbdgmnlrsʃzʒʧ".split(""));
	_g.inst.set("Pirahã (very simple)", "ptkmnh".split(""));
	_g.inst.set("Hawaiian-ish", "hklmnpwʔ".split(""));
	_g.inst.set("Greenlandic-ish", "ptkqvsgrmnŋlj".split(""));
	_g.inst.set("Arabic-ish", "tksʃdbqɣxmnlrwj".split(""));
	_g.inst.set("Arabic-lite", "tkdgmnsʃ".split(""));
	_g.inst.set("English-lite", "ptkbdgmnszʒʧhjw".split(""));
	
	$r0 = _g
	return $r0})(this)
Consts.vowel_sets = (function($this) {var $r0
	var _g = new StringMap();
	_g.inst.set("Default", "aeiou".split(""));
	_g.inst.set("3-vowel a i u", "aiu".split(""));
	_g.inst.set("Extra A E I", "aeiouAEI".split(""));
	_g.inst.set("Extra U", "aeiouU".split(""));
	_g.inst.set("5-vowel a i u A I", "aiuAI".split(""));
	_g.inst.set("3-vowel e o u", "eou".split(""));
	_g.inst.set("Extra A O U", "aeiouAOU".split(""));
	
	$r0 = _g
	return $r0})(this)
Consts.sibilant_sets = (function($this) {var $r0
	var _g = new StringMap();
	_g.inst.set("Just s", ["s"]);
	_g.inst.set("s ʃ", ["s", "ʃ"]);
	_g.inst.set("s ʃ f", ["s", "ʃ", "f"]);
	
	$r0 = _g
	return $r0})(this)
Consts.liquid_sets = (function($this) {var $r0
	var _g = new StringMap();
	_g.inst.set("r l", "rl".split(""));
	_g.inst.set("Just r", "r".split(""));
	_g.inst.set("Just l", "l".split(""));
	_g.inst.set("w j", "wj".split(""));
	_g.inst.set("r l w j", "rlwj".split(""));
	
	$r0 = _g
	return $r0})(this)
Consts.final_sets = (function($this) {var $r0
	var _g = new StringMap();
	_g.inst.set("m n", "mn".split(""));
	_g.inst.set("s k", "sk".split(""));
	_g.inst.set("m n ŋ", "mnŋ".split(""));
	_g.inst.set("s ʃ z ʒ", "sʃzʒ".split(""));
	
	$r0 = _g
	return $r0})(this)
Consts.syllable_structures = ["CVC", "CVV?C", "CVVC?", "CVC?", "CV", "VC", "CVF", "C?VC", "CVF?", "CL?VC", "CL?VF", "S?CVC", "S?CVF", "S?CVC?", "C?VF", "C?VC?", "C?VF?", "C?L?VC", "VC", "CVL?C?", "C?VL?C", "C?VLC?"]
Consts.phrase_structures = ["DS", "DSGN", "DNGN", "NGS", "D?S", "S?N", "D?SN?", "DSN?", "D?SG?N", "D?NSG?", "D?NSG", "D?SG?N?", "D?G?NS"]
Consts.default_ortho = (function($this) {var $r0
	var _g = new StringMap();
	_g.inst.set("ʃ", "sh");
	_g.inst.set("ʒ", "zh");
	_g.inst.set("ʧ", "ch");
	_g.inst.set("ʤ", "j");
	_g.inst.set("ŋ", "ng");
	_g.inst.set("j", "y");
	_g.inst.set("x", "kh");
	_g.inst.set("ɣ", "gh");
	_g.inst.set("ʔ", "‘");
	_g.inst.set("A", "á");
	_g.inst.set("E", "é");
	_g.inst.set("I", "í");
	_g.inst.set("O", "ó");
	_g.inst.set("U", "ú");
	
	$r0 = _g
	return $r0})(this)
Consts.corthsets = (function($this) {var $r0
	var _g = new StringMap();
	_g.inst.set("Default", new StringMap());
	{
		var _g1 = new StringMap();
		_g1.inst.set("ʃ", "š");
		_g1.inst.set("ʒ", "ž");
		_g1.inst.set("ʧ", "č");
		_g1.inst.set("ʤ", "ǧ");
		_g1.inst.set("j", "j");
		_g.inst.set("Slavic", _g1);
	};
	{
		var _g2 = new StringMap();
		_g2.inst.set("ʃ", "sch");
		_g2.inst.set("ʒ", "zh");
		_g2.inst.set("ʧ", "tsch");
		_g2.inst.set("ʤ", "dz");
		_g2.inst.set("j", "j");
		_g2.inst.set("x", "ch");
		_g.inst.set("German", _g2);
	};
	{
		var _g3 = new StringMap();
		_g3.inst.set("ʃ", "ch");
		_g3.inst.set("ʒ", "j");
		_g3.inst.set("ʧ", "tch");
		_g3.inst.set("ʤ", "dj");
		_g3.inst.set("x", "kh");
		_g.inst.set("French", _g3);
	};
	{
		var _g4 = new StringMap();
		_g4.inst.set("ʃ", "x");
		_g4.inst.set("ʧ", "q");
		_g4.inst.set("ʤ", "j");
		_g.inst.set("Chinese (pinyin)", _g4);
	};
	
	$r0 = _g
	return $r0})(this)
Consts.vorthsets = (function($this) {var $r0
	var _g = new StringMap();
	_g.inst.set("Ácutes", new StringMap());
	{
		var _g1 = new StringMap();
		_g1.inst.set("A", "ä");
		_g1.inst.set("E", "ë");
		_g1.inst.set("I", "ï");
		_g1.inst.set("O", "ö");
		_g1.inst.set("U", "ü");
		_g.inst.set("Ümlauts", _g1);
	};
	{
		var _g2 = new StringMap();
		_g2.inst.set("A", "â");
		_g2.inst.set("E", "ê");
		_g2.inst.set("I", "y");
		_g2.inst.set("O", "ô");
		_g2.inst.set("U", "w");
		_g.inst.set("Welsh", _g2);
	};
	{
		var _g3 = new StringMap();
		_g3.inst.set("A", "au");
		_g3.inst.set("E", "ei");
		_g3.inst.set("I", "ie");
		_g3.inst.set("O", "ou");
		_g3.inst.set("U", "oo");
		_g.inst.set("Diphthongs", _g3);
	};
	{
		var _g4 = new StringMap();
		_g4.inst.set("A", "aa");
		_g4.inst.set("E", "ee");
		_g4.inst.set("I", "ii");
		_g4.inst.set("O", "oo");
		_g4.inst.set("U", "uu");
		_g.inst.set("Doubles", _g4);
	};
	
	$r0 = _g
	return $r0})(this)
Consts.rewritesets = (function($this) {var $r0
	var _g = new StringMap();
	_g.inst.set("None", []);
	_g.inst.set("No double sounds", [{"character": "", "rule": "(.)\\1", "replaceWith": "$1"}]);
	_g.inst.set("No vowels at end", [{"character": "", "rule": "V$", "replaceWith": ""}]);
	_g.inst.set("No u followed by vowels", [{"character": "u", "rule": "_V", "replaceWith": ""}]);
	
	$r0 = _g
	return $r0})(this)