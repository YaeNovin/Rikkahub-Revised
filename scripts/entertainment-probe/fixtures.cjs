// All birth inputs and assessment questions below are synthetic QA fixtures.
(function(root,factory){if(typeof module==='object')module.exports=factory();else root.EntertainmentFixtures=factory();})(typeof globalThis==='object'?globalThis:this,function(){
  return {
    birth:{year:2020,month:11,date:1,hour:16,minute:30,latitude:40,longitude:-70},
    calendar:[
      ['official-1986',1986,5,29,12,0,0],['birth-1990',1990,12,23,8,37,0],
      ['leap-day',2000,2,29,12,0,0],['leap-month',2023,3,22,12,0,0],
      ['lichun-before',2024,2,4,16,26,52],['lichun-after',2024,2,4,16,26,54],
      ['before-zi',2023,1,22,22,59,0],['zi-start',2023,1,22,23,0,0],
      ['zi-end',2023,1,22,23,59,0],['next-day',2023,1,23,0,0,0],
      ['dst-wall-clock',1991,4,14,2,30,0],['invalid-date',2023,2,29,12,0,0],
    ],
    houseSystems:['placidus','koch','campanus','whole-sign','equal-house','regiomontanus','topocentric'],
    signs:['白羊座','金牛座','双子座','巨蟹座','狮子座','处女座','天秤座','天蝎座','射手座','摩羯座','水瓶座','双鱼座'],
    grammar:{origin:['#sign#：#mood#。今日小任务：#task#。幸运色：#color#。'],
      mood:['给灵感留一个位置','把节奏放慢半拍','适合完成一件小事','试着从另一个角度看故事'],
      task:['为虚构的小镇起个名字','拍下一处蓝色','给未来的自己写一句话','把一个旧点子改成三行诗'],
      color:['\\#68B4E8','\\#F7AC71','\\#AD8ADD','\\#7BC9A4']},
    survey:{title:'奇幻旅伴 · 趣味小测',description:'合成题目，仅用于验证原版问答与计分；不是心理量表。',locale:'zh-cn',
      showProgressBar:'top',showQuestionNumbers:'off',completeText:'查看结果',pageNextText:'下一页',pagePrevText:'上一页',
      calculatedValues:[{name:'exploration',expression:'iif({path} = \'trail\', 2, 0) + iif({gift} = \'map\', 2, 0) + {energy}',includeIntoResult:true}],
      pages:[{name:'first',elements:[
        {type:'radiogroup',name:'path',title:'故事开始时，你会走哪条路？',isRequired:true,choices:[{value:'trail',text:'穿过未知森林的小径'},{value:'town',text:'通往熟悉小镇的大路'}]},
        {type:'radiogroup',name:'gift',title:'只能带上一件礼物，你会选？',isRequired:true,choices:[{value:'map',text:'一张没有终点的地图'},{value:'book',text:'一本写满故事的笔记'}]},
        {type:'text',name:'place',title:'给发现的小地方起个名字',visibleIf:"{path} = 'trail'",isRequired:true},
      ]},{name:'second',elements:[{type:'rating',name:'energy',title:'此刻的冒险电量',rateMin:1,rateMax:5,isRequired:true}]}],
      completedHtml:'<h3>你的探索值：{exploration}</h3><p>这是测试规则得分，可回看填写内容。</p>'},
  };
});
